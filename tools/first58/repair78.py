"""Inspect a claimed recovery copy or finish its interrupted registration."""
from pathlib import Path
import contextlib

from . import dedicated74 as base, dedicated77 as recovery
from .bridge67 import read, write
from .common import inventory, json_write, safe, sha
from .dedicated75 import History75
from .install70 import files, policy

RECOVERY_FIELDS = {'schema', 'run', 'sourceRun', 'generation', 'release', 'label',
                   'ticket', 'inventory', 'profile', 'kind'}


def target_root(root, claim):
    target = safe(Path(claim['targetRoot']))
    if root == target or root in target.parents or target in root.parents:
        raise ValueError('RECOVERY78_ROOTS')
    if not target.is_dir():
        raise ValueError('RECOVERY78_TARGET_MISSING')
    return target


def read_binding(root, settings, claim, target, *, verify_profile=True):
    target_key = base.owner_key(target)
    target_settings = base.read_legacy_settings(target, target_key)
    if verify_profile:
        base.check_initial_profile(target, target_settings)
    target_run = target_settings['run']
    for version in (75, 76, 77):
        if read(target / f'owner{version}', target_key) != dict(schema=str(version), run=target_run):
            raise ValueError('RECOVERY78_OWNER')
    marker = read(target / 'recovery77', target_key)
    generation = int(claim['generation'])
    if (set(marker) != RECOVERY_FIELDS or marker['schema'] != '77'
            or marker['run'] != target_run or claim['targetRun'] != target_run
            or marker['sourceRun'] != settings['run']
            or any(marker[key] != claim[key] for key in ('generation', 'ticket'))
            or target_settings.get('initialGeneration', 0) != generation
            or target_settings['source'] != str(root / f'generations/server-{generation}')
            or target_settings['initialInventory'] != marker['inventory']):
        raise ValueError('RECOVERY78_BINDING')
    return target_settings, target_key, marker


def registration(target, marker, target_key):
    path = safe(target / 'recovery77.ready')
    expected = dict(schema='77', run=marker['run'], ticket=marker['ticket'])
    ready = path.exists()
    if ready and read(path, target_key) != expected:
        raise ValueError('RECOVERY78_READY_CONFLICT')
    barrier = safe(target / 'import77.pending')
    if barrier.exists():
        if not barrier.is_file():
            raise ValueError('RECOVERY78_BINDING')
        if (target / 'started74').exists():
            raise ValueError('RECOVERY78_ALREADY_STARTED')
        return 'PENDING'
    if not ready:
        raise ValueError('RECOVERY78_NOT_READY')
    return 'READY'


def check_publisher(root, target, names):
    if any(sha(target / 'publisher73' / name, 256) != sha(root / 'publisher73' / name, 256)
           for name in names):
        raise ValueError('RECOVERY78_IDENTITY')


def describe_successor(root, settings, claim):
    if claim is None:
        return dict(successor='', successorState='NONE', successorCode='', successorTicket='', repairPending=False)
    try:
        target = target_root(root, claim)
        _, target_key, marker = read_binding(root, settings, claim, target,
                                               verify_profile=not (target / 'migration77').is_file())
        check_publisher(root, target, ('public.der',))
        phase = registration(target, marker, target_key)
    except (OSError, ValueError) as error:
        return dict(successor=claim['targetRoot'], successorState='CHECK_REQUIRED',
                    successorCode=recovery.failure(error), successorTicket='', repairPending=False)
    return dict(successor=str(target), successorState=phase, successorCode='',
                successorTicket=recovery.claim_token(claim), repairPending=phase == 'PENDING')


def inspect(root):
    root = safe(root)
    with recovery.owner_lease(root):
        settings, key = base.settings(root)
        claim = recovery.successor_claim(root, settings, key)
        return describe_successor(root, settings, claim)['repairPending']


def catalog_origin(selected):
    """Find the signed source of a selected, unused recovery copy."""
    root = safe(selected)
    if not (root / 'recovery77').is_file():
        return root
    if (root / 'started74').is_file() and not (root / 'migration77').is_file():
        return root  # Its own saved checkpoints are now the relevant ones.
    with recovery.owner_lease(root):
        key = base.owner_key(root)
        target = base.read_legacy_settings(root, key)
        profile = safe(Path(target['source']))
        if profile.parent.name != 'generations':
            raise ValueError('RECOVERY78_BINDING')
        origin = profile.parent.parent
    if not origin.is_dir() or origin == root:
        raise ValueError('RECOVERY78_CLAIM')
    with recovery.owner_lease(origin):
        key = base.owner_key(origin)
        settings = base.read_legacy_settings(origin, key)
        claim = checked_claim(origin, settings, key, None)
        if target_root(origin, claim) != root:
            raise ValueError('RECOVERY78_BINDING')
        read_binding(origin, settings, claim, root, verify_profile=False)
    return origin


def checked_claim(root, settings, key, expected):
    claim = recovery.successor_claim(root, settings, key)
    if claim is None:
        raise ValueError('RECOVERY78_CLAIM')
    if expected is not None and recovery.claim_token(claim) != expected:
        raise ValueError('DEDICATED77_SELECTION_CHANGED')
    return claim


def open_successor(root, expected):
    root = safe(root)
    with recovery.owner_lease(root):
        key = base.owner_key(root)
        settings = base.read_legacy_settings(root, key)
        claim = checked_claim(root, settings, key, expected)
        target = target_root(root, claim)
        _, target_key, marker = read_binding(root, settings, claim, target,
                                               verify_profile=not (target / 'migration77').is_file())
        check_publisher(root, target, ('public.der',))
        if registration(target, marker, target_key) != 'READY':
            raise ValueError('DEDICATED77_INCOMPLETE_RECOVERY')
        return dict(schema=78, root=str(target), generation=int(marker['generation']), release=marker['release'])


def complete_registration(target, target_key, marker, *, repaired):
    ready = dict(schema='77', run=marker['run'], ticket=marker['ticket'])
    report = dict(schema=78 if repaired else 77, phase='READY_TO_START', root=str(target),
                  generation=int(marker['generation']), sourceProfileModified=False, oldCohortCopied=False)
    if repaired:
        report['repairedRegistration'] = True
    write(target / 'recovery77.ready', target_key, ready)
    json_write(target / 'recovery77-report.json', report)
    (target / 'import77.pending').unlink()


@contextlib.contextmanager
def check_copy(project, java, root, settings, key, target, target_settings, target_key, marker):
    # Keep both world locks across the final registration when they exist.
    generation = int(marker['generation'])
    selected, kind = recovery.selection(root, settings, key, generation)
    if (kind != marker['kind'] or any(selected[field] != marker[field] for field in ('profile', 'release', 'label'))
            or recovery.ticket(root, settings, key, generation, recovery.generations(root), selected) != marker['ticket']):
        raise ValueError('RECOVERY78_SOURCE_CHANGED')
    if recovery.generations(target) != [generation]:
        raise ValueError('RECOVERY78_GENERATIONS')
    profile = target / f'generations/server-{generation}'
    source = root / f'generations/server-{generation}'
    source_level, target_level = settings['level'], target_settings['level']
    target_lock = (base.stopped_world(profile, target_level) if (profile / target_level / 'session.lock').exists()
                   else contextlib.nullcontext())
    with base.stopped_world(source, source_level), target_lock:
        if (base.digest(base.tree(source, source_level)) != marker['profile']
                or base.digest(base.tree(profile, target_level)) != marker['profile']
                or inventory(profile) != marker['inventory']):
            raise ValueError('RECOVERY78_COPY_CHANGED')
        session = dict(schema='74', run=target_settings['run'], generation=str(generation), inventory=marker['inventory'],
                       **{name: target_settings[name] for name in ('minecraft', 'neoforge', 'auth', 'bind', 'port')})
        if read(target / f'server-{generation}.session', target_key) != session:
            raise ValueError('RECOVERY78_SESSION')
        check_publisher(root, target, ('public.der', 'private.der'))
        history = History75(target, target_key, target_settings['run']).rows
        copy = dict(phase='RECOVERED_COPY', source=str(generation), target=str(generation),
                    release=marker['release'], inventory=marker['inventory'])
        if len(history) != 1 or any(history[0][field] != value for field, value in copy.items()):
            raise ValueError('RECOVERY78_HISTORY')
        if marker['release'] != 'none':
            folder = target / 'releases' / base.label(marker['label'])
            info = base.core(project, java, 'verify-history', folder, target / 'publisher73/public.der')
            installed = files(profile / 'mods')
            if (info['release'] != marker['release'] or base.digest(base.tree(folder, 'unused')) != selected['pair']
                    or policy(profile / 'mods', folder / 'server.zip', info)['after'] != installed):
                raise ValueError('RECOVERY78_RELEASE')
            publication = dict(schema='75', run=target_settings['run'], label=marker['label'], release=marker['release'])
            if read(target / 'publication75', target_key) != publication:
                raise ValueError('RECOVERY78_PUBLICATION')
        yield


def repair(project, root, java, expected=None):
    root, project = safe(root), safe(project)
    with recovery.owner_lease(root):
        settings, key = base.settings(root)
        claim = checked_claim(root, settings, key, expected)
        target = target_root(root, claim)
        with recovery.owner_lease(target):
            if (target / 'started74').exists():
                raise ValueError('RECOVERY78_ALREADY_STARTED')
            target_settings, target_key, marker = read_binding(root, settings, claim, target)
            if (target / 'control73').exists() or any(target.glob('server-*.status')):
                raise ValueError('RECOVERY78_RUNTIME_HISTORY')
            phase = registration(target, marker, target_key)
            generation = int(marker['generation'])
            with check_copy(project, java if java is not None else settings['java'],
                            root, settings, key, target, target_settings, target_key, marker):
                if phase == 'PENDING':
                    from .https78 import inherit as inherit_https
                    from .publication85 import inherit as inherit_renewal
                    inherit_https(root, target)
                    inherit_renewal(root, target)
                    complete_registration(target, target_key, marker, repaired=True)
            return dict(schema=78, root=str(target), generation=generation, release=marker['release'],
                        started=False, repairedRegistration=True)
