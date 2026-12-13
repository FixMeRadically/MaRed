/* MaRed desktop connector. Load through Blockbench > Plugins > Load from file. */
(function () {
    'use strict';
    const Buffer = require('buffer').Buffer;
    const LIMIT = 4 * 1024 * 1024;
    const MAX_WIRE = 26 * 1024 * 1024;
    const modes = {edit: 'Edit', paint: 'Paint', animate: 'Animate'};
    const documents = new Map();
    const events = ['finish_edit', 'undo', 'redo'];
    const actions = [];
    let socket, timer, heartbeat, saveTimer, selectTimer, active, requested, saving;
    let session = '', incoming = '', sequence = 0, writable = false, synchronized = false;
    const hint = message => Blockbench.showQuickMessage('MaRed: ' + message, 5000);

    function send(message) {
        if (!socket || socket.destroyed) return false;
        socket.write(JSON.stringify(message) + '\n');
        return true;
    }

    function compile(project) {
        if (!project || Project !== project) return null;
        let text = Codecs.project.compile({bitmaps: true, absolute_paths: false, reference_images: false});
        if (typeof text !== 'string') text = JSON.stringify(text);
        if (Buffer.byteLength(text, 'utf8') > LIMIT) throw new Error('Model exceeds 4 MiB');
        return text;
    }

    function setMode(id) {
        if (!Object.hasOwn(modes, id)) return;
        const mode = Modes.options[id];
        if (!mode || typeof mode.select !== 'function' || (mode.condition && !Condition(mode.condition))) {
            hint(modes[id] + ' is unavailable for this model format.');
            return;
        }
        mode.select();
    }

    function stopSaving() {
        clearTimeout(saveTimer);
        const previous = saving;
        saving = null;
        return previous;
    }

    function stopSelecting() {
        clearTimeout(selectTimer);
        requested = null;
    }

    function disconnect() {
        clearTimeout(timer);
        clearInterval(heartbeat);
        stopSaving();
        stopSelecting();
        session = '';
        synchronized = false;
        incoming = '';
        if (socket) {
            const peer = socket;
            socket = null;
            peer.destroy();
        }
    }

    function flush(explicit = false) {
        clearTimeout(timer);
        if (saving || (requested && requested.sent) || !synchronized || !writable || !active) return;
        const content = compile(active.project);
        if (content === null) return;
        if (content === active.clean && !(explicit && active.fresh)) {
            sendSelection();
            return;
        }
        const ticket = {sequence: ++sequence, content, asset: active};
        if (!send({type: 'save', session, path: active.path, sequence: ticket.sequence, content})) return;
        saving = ticket;
        saveTimer = setTimeout(() => {
            if (saving !== ticket) return;
            stopSaving();
            stopSelecting();
            synchronized = false;
            send({type: 'conflict', session});
            hint('No save acknowledgment. Keep a local copy and reconnect.');
        }, 60000);
    }

    function tryFlush(explicit = false) {
        try {
            flush(explicit);
        } catch (error) {
            stopSelecting();
            hint(error.message);
        }
    }

    function changed() {
        if (!synchronized || !active || Project !== active.project) return;
        clearTimeout(timer);
        timer = setTimeout(() => tryFlush(), 250);
    }

    function selectAsset(path, mode, create, reload = false) {
        if (requested) return;
        requested = {path, mode, create, reload, sent: false};
        if (saving) return;
        if (!reload && writable && active && Project === active.project && synchronized) tryFlush();
        else sendSelection();
    }

    function sendSelection() {
        if (!requested || requested.sent) return;
        requested.sent = true;
        send({type: 'select', session, path: requested.path, mode: requested.mode, create: requested.create, reload: requested.reload});
        selectTimer = setTimeout(() => { stopSelecting(); hint('MaRed did not open the requested asset.'); }, 30000);
    }

    function activeKey(data) {
        return String(data.projectKey || data.project || '') + '\u0000' + data.path;
    }

    function openModel(data) {
        session = data.session;
        const key = activeKey(data);
        const freshRevision = requested && requested.reload && requested.path === data.path;
        if (freshRevision) documents.delete(key);
        let document = documents.get(key);
        if (document && (!document.project || !ModelProject.all.includes(document.project))) {
            documents.delete(key);
            document = null;
        }
        if (!freshRevision && !document && active && active.key === key && ModelProject.all.includes(active.project)) document = active;
        if (document && document.source !== data.content && document.project !== Project) {
            // Avoid silently replacing a background tab with unknown edits.
            document.project.select();
        }
        const existing = document && Project === document.project ? compile(document.project) : null;
        const acknowledged = saving && saving.asset === document && saving.content === data.content;
        if (document && document.source !== data.content && existing !== null && existing !== document.clean
                && existing !== data.content && !acknowledged) {
            stopSelecting();
            stopSaving();
            synchronized = false;
            send({type: 'conflict', session: data.session});
            hint('A newer Workspace revision is available. The local draft is still open; save a copy before opening the latest revision.');
            return;
        }
        if (document && document.source === data.content) {
            if (Project !== document.project) document.project.select();
        } else if (document && (existing === data.content || acknowledged)) {
            document.source = data.content;
            document.clean = data.content;
        } else {
            const model = JSON.parse(data.content);
            if (!model || !model.meta || typeof model.meta !== 'object') throw new Error('Invalid bbmodel');
            const previousProject = Project;
            Codecs.project.load(model, {path: data.path, no_file: true});
            if (!Project || Project === previousProject) throw new Error('Blockbench did not open the model');
            const previous = document;
            document = {key, path: data.path, project: Project, source: data.content, clean: compile(Project)};
            documents.set(key, document);
            if (previous && existing === previous.clean && previous.project !== document.project) {
                previous.project.saved = true;
                previous.project.close();
                if (Project !== document.project) document.project.select();
            }
        }
        active = document;
        active.fresh = !!data.newAsset;
        writable = !!data.editable;
        synchronized = true;
        stopSaving();
        stopSelecting();
        send({type: 'loaded', session, protocol149: true, catalogV1: true});
        setMode(data.mode || 'edit');
        hint(data.path + (writable ? '' : ' (read only)'));
        changed();
    }

    function openCatalog(data) {
        const paths = Array.isArray(data.paths) ? data.paths : [];
        const anchor = paths.includes(data.path) ? data.path : paths[0];
        const fields = {
            mode: {label: 'Blockbench mode', type: 'select', options: modes, value: data.mode || 'edit'},
            create: {label: 'New model', type: 'checkbox', value: paths.length === 0},
            name: {label: 'New relative .bbmodel path', type: 'text', value: 'models/model.bbmodel', condition: form => form.create}
        };
        if (paths.length) fields.path = {label: 'Model', type: 'select',
            options: Object.fromEntries(paths.map(path => [path, path])), value: anchor, condition: form => !form.create};
        new Dialog({
            id: 'mared_workspace_assets', title: 'MaRed · ' + (data.project || 'Workspace'), form: fields,
            onConfirm(form) {
                const path = form.create ? String(form.name).trim() : form.path;
                if (!path || !path.toLowerCase().endsWith('.bbmodel')) return hint('Choose a relative .bbmodel path.');
                this.hide();
                selectAsset(path, form.mode, !!form.create);
            }
        }).show();
    }

    function message(data) {
        if (data.type === 'load') {
            openModel(data);
            return;
        }
        if (data.session !== session) return;
        if (data.type === 'catalog') openCatalog(data);
        else if (data.type === 'navigate') selectAsset(data.path, data.mode, !!data.create);
        else if (data.type === 'mode') { stopSelecting(); setMode(data.mode); }
        else if (data.type === 'selection_error') { stopSelecting(); hint(data.message || 'Asset unavailable.'); }
        else if (data.type === 'rights') {
            writable = !!data.editable;
            hint(writable ? 'Editing allowed' : 'Read only; local edits preserved');
            if (writable) tryFlush();
        } else if (data.type === 'saved' && saving && data.sequence === saving.sequence) {
            const ticket = stopSaving();
            ticket.asset.source = typeof data.content === 'string' ? data.content : ticket.content;
            ticket.asset.clean = ticket.asset.source;
            ticket.asset.fresh = false;
            if (Project === ticket.asset.project) tryFlush();
            else sendSelection();
        } else if (data.type === 'error') {
            stopSaving();
            stopSelecting();
            synchronized = false;
            hint(data.message || 'Synchronization stopped; local edits preserved.');
        }
    }

    function connect(pairing) {
        const match = /^127\.0\.0\.1:(\d{1,5})\/([a-f0-9]{64})$/.exec(String(pairing).trim());
        if (!match || +match[1] < 1 || +match[1] > 65535) return hint('Copy the connection code from MaRed.');
        disconnect();
        try {
            const net = require('net', {optional: false, message: 'Connect only to MaRed on this computer (127.0.0.1).'});
            if (!net) throw new Error('Network permission denied');
            socket = net.createConnection({host: '127.0.0.1', port: +match[1]});
        } catch (error) { hint(error.message); return; }
        const peer = socket;
        peer.setEncoding('utf8');
        peer.setNoDelay(true);
        peer.on('connect', () => {
            if (socket !== peer) { peer.destroy(); return; }
            peer.write('MARED148 ' + match[2] + '\n');
            heartbeat = setInterval(() => send({type: 'ping'}), 5000);
        });
        peer.on('data', chunk => {
            if (socket !== peer) return;
            incoming += chunk;
            if (Buffer.byteLength(incoming, 'utf8') > MAX_WIRE) { hint('Message too large'); disconnect(); return; }
            let end;
            while ((end = incoming.indexOf('\n')) !== -1) {
                const line = incoming.slice(0, end);
                incoming = incoming.slice(end + 1);
                try { message(JSON.parse(line)); }
                catch (error) { hint(error.message); disconnect(); return; }
            }
        });
        peer.on('error', () => { if (socket === peer) { hint('Connection failed; check MaRed and reconnect.'); disconnect(); } });
        peer.on('close', () => { if (socket === peer) { hint('Disconnected. Local model tabs remain open.'); disconnect(); } });
    }

    function addAction(id, name, icon, click, condition) {
        const action = new Action(id, {name, icon, click, condition});
        actions.push(action);
        MenuBar.addAction(action, 'tools');
    }

    Plugin.register('mared_desktop148', {
        title: 'MaRed Desktop Bridge', author: 'MaRed', version: '1.1.0', variant: 'desktop',
        description: 'Open Workspace models in Edit, Paint or Animate and synchronize revisions with MaRed.',
        onload() {
            addAction('mared_connect148', 'Connect to MaRed', 'sync', () => new Dialog({
                id: 'mared_pair148', title: 'Connect to MaRed',
                form: {pairing: {label: 'Connection code from MaRed', type: 'text'}},
                onConfirm(form) { this.hide(); connect(form.pairing); }
            }).show());
            addAction('mared_workspace_assets', 'MaRed Workspace Models', 'folder_open',
                () => send({type: 'catalog', session}), () => !!session);
            addAction('mared_save_workspace', 'Save to MaRed Workspace', 'cloud_upload',
                () => tryFlush(true), () => !!active && Project === active.project && writable && synchronized);
            addAction('mared_reload_workspace', 'Open Latest MaRed Revision', 'restore',
                () => selectAsset(active.path, Modes.selected ? Modes.selected.id : 'edit', false, true),
                () => !!session && !!active && !active.fresh && !requested);
            addAction('mared_save_copy', 'Save MaRed Model Copy', 'save_as',
                () => Codecs.project.export(), () => !!Project);
            for (const event of events) Blockbench.on(event, changed);
            Blockbench.on('select_project', changed);
        },
        onunload() {
            disconnect();
            for (const action of actions.splice(0)) action.delete();
            for (const event of events) Blockbench.removeListener(event, changed);
            Blockbench.removeListener('select_project', changed);
        }
    });
}());
