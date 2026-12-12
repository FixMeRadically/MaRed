"""Owner-local migration of the signed game and HTTPS addresses, independent of mod and world changes."""
from pathlib import Path
import json
import shutil
import uuid
from urllib.parse import urlsplit

from . import dedicated74 as base, https78, publication79, publication83
from .bridge67 import read, write
from .common import safe


def published(project, root, *args, checkpoint=None):
    return publication83.command(project, root, 'com.fixmer.genesis.technology.server.remote.Renewal85',
                                 *args, checkpoint=checkpoint)


def paths(root, label):
    base.label(label)
    return safe(root / 'route-candidates' / label), safe(root / 'releases' / label)


def reconfigure(project, root, settings, key, seed, game, endpoint, cert, private_key, bind):
    from .automatic156 import command_result, distribution_bind, initial_addresses, submit_retry, wait_command
    from .dedicated75 import submit
    from .inplace104 import lease

    if not game and not endpoint:
        return seed
    with lease(root / 'route-config.lock'):
        selected = root / 'publication75'
        if not selected.is_file():
            return seed
        before = read(selected, key)
        if before['run'] != settings['run'] or seed.parent != root / 'releases' / before['label']:
            raise ValueError('SERVER_ROUTE_BASELINE_CHANGED')
        current = published(project, root, 'inspect', root / 'publisher73', seed.parent)
        next_endpoint = endpoint or current['endpoint']
        next_game = game or (current['game'] if next_endpoint == current['endpoint'] else '')
        next_game, next_endpoint = initial_addresses(settings, next_game, next_endpoint)
        old_tls = https78.load(root)[2]
        if bool(cert) != bool(private_key):
            raise ValueError('HTTPS159_CERT_PAIR_REQUIRED')
        if (next_game, next_endpoint) == (current['game'], current['endpoint']):
            if old_tls and (cert or bind):
                material = (cert or old_tls['cert'], private_key or old_tls['key'], bind or old_tls['bind'])
                if material != (old_tls['cert'], old_tls['key'], old_tls['bind']):
                    https78.save(project, root, seed, Path(material[0]), Path(material[1]), material[2],
                                 Path(settings['java']))
            return seed
        if settings.get('deviceRollout') is not True:
            raise ValueError('SERVER_ROUTE_NEW_OWNER_REQUIRED')
        if not base.published_port_matches(settings, next_game):
            raise ValueError('AUTO156_GAME_PORT')
        publication79.available(root, key)
        label = 'route-' + uuid.uuid4().hex
        draft, target = paths(root, label)
        draft.parent.mkdir(exist_ok=True)
        if not cert:
            same_host = old_tls and urlsplit(old_tls['endpoint']).hostname == urlsplit(next_endpoint).hostname
            if same_host:
                cert, private_key = old_tls['cert'], old_tls['key']
            else:
                identity = publication83.command(project, root, 'com.fixmer.genesis.technology.server.remote.TlsIdentity159',
                                                 root / 'publisher73', root / 'tls159', next_endpoint)
                cert, private_key = identity['cert'], identity['key']
        use_bind = bind or distribution_bind(settings, next_endpoint)
        proposal = published(project, root, 'route', root / 'publisher73', seed.parent, draft.parent,
                             label, next_game, next_endpoint)
        queued = False
        try:
            tls = https78.check(project, root, draft / 'public', Path(cert), Path(private_key), use_bind, Path(settings['java']))
            tls['public'] = str(target / 'public')
            prepared = dict(schema='1', run=settings['run'], label=label, source=before['label'],
                            sourceRelease=before['release'], release=proposal['release'], config=json.dumps(tls))
            write(draft / 'route.intent', key, prepared)
            request = submit_retry(submit, root, 'PUBLISH_ROUTE', label)
            queued = True
            for state in wait_command(root, key, settings['run'], request, 420):
                result, _ = command_result(root, key, settings['run'], request, state)
                if result == 'COMPLETED':
                    active = read(selected, key)
                    if active['label'] != label or active['release'] != proposal['release']:
                        raise ValueError('SERVER_ROUTE_BASELINE_CHANGED')
                    return target / 'public'
        except Exception:
            # The controller may already own a queued request. Its signed selection journal resolves that case.
            if not queued and draft.is_dir():
                shutil.rmtree(draft)
            raise


def commit(rollout, label):
    owner, root, key = rollout.o, rollout.root, rollout.key
    selected = root / 'publication75'
    config_file = root / 'https78.cfg'
    journal = root / 'route.pending'
    draft, target = paths(root, label)
    if rollout.pending or rollout.fence or owner.changes.load() or journal.exists() or (root / 'review104').exists():
        raise ValueError('FOLDER118_BUSY')
    if target.exists():
        raise ValueError('FOLDER118_ACTIVE_ROUND')
    if (root / 'control73/active73').is_file():
        if rollout.tool('inspect', root)['phase'] not in {'CANCELLED','CLOSED'}:
            raise ValueError('FOLDER118_ACTIVE_ROUND')
        rollout.tool('close', root)
    old = read(selected, key)
    proposal = read(draft / 'route.intent', key)
    if set(proposal) != {'schema','run','label','source','sourceRelease','release','config'} or any(
            proposal[field] != expected for field, expected in {
                'schema': '1', 'run': owner.run, 'label': label, 'source': old['label'], 'sourceRelease': old['release']
            }.items()):
        raise ValueError('SERVER_ROUTE_BASELINE_CHANGED')
    old_pair = root / 'releases' / base.label(old['label'])
    identity = root / 'publisher73'
    before = published(owner.app, root, 'inspect', identity, old_pair, checkpoint=rollout.report_source_progress)
    after = published(owner.app, root, 'inspect', identity, draft, checkpoint=rollout.report_source_progress)
    if any(before[field] != after[field] for field in
           ('clientSeal','serverSeal','distribution','signer','minecraft','neoforge')):
        raise ValueError('SERVER_ROUTE_CODE_CHANGED')
    proof = rollout.tool('verify', draft, identity / 'public.der')
    if proof['parent'] != old['release'] or proof['release'] != proposal['release'] or int(after['sequence']) <= int(before['sequence']):
        raise ValueError('SERVER_ROUTE_BASELINE_CHANGED')
    rollout.verify_baseline(old, rollout.tool('verify-history', old_pair, identity / 'public.der'))
    proposed = json.loads(proposal['config'])
    verified = https78.check(owner.app, root, draft / 'public', Path(proposed['cert']), Path(proposed['key']),
                             proposed['bind'], Path(owner.c['java']))
    verified.update(public=str(target / 'public'), revision=proposed['revision'])
    if verified != proposed or proposed['endpoint'] != after['endpoint'] or read(selected, key) != old:
        raise ValueError('SERVER_ROUTE_BASELINE_CHANGED')
    rollout.checkpoint()
    prior_config = read(config_file, key) if config_file.is_file() else None
    next_selection = dict(schema='75', run=owner.run, label=label, release=after['release'])
    write(journal, key, dict(schema='1', label=label, before=json.dumps(old), after=json.dumps(next_selection),
                             priorConfig=json.dumps(prior_config), nextConfig=json.dumps(verified)))
    try:
        draft.rename(target)
        write(config_file, key, verified)
        write(selected, key, next_selection)
        rollout.services120.withdraw()
        journal.unlink()
    except Exception:
        restore(root, key)
        raise
    rollout.baseline_binding = (label, after['release'], owner.expected)
    if hasattr(owner, 'history104'):
        owner.history104.append('RELEASE','ROUTE_CHANGED',owner.generation,label=label,release=after['release'])


def restore(root, key):
    """An interrupted selection returns to the last complete signed pair."""
    journal = root / 'route.pending'
    if not journal.exists():
        return
    state = read(journal, key)
    if set(state) != {'schema','label','before','after','priorConfig','nextConfig'} or state['schema'] != '1':
        raise ValueError('SERVER_ROUTE_RECOVERY')
    draft, target = paths(root, state['label'])
    selected, config_file = root / 'publication75', root / 'https78.cfg'
    old, new = json.loads(state['before']), json.loads(state['after'])
    prior, requested = json.loads(state['priorConfig']), json.loads(state['nextConfig'])
    current_config = read(config_file, key) if config_file.is_file() else None
    if read(selected, key) not in (old, new) or current_config not in (prior, requested) or target.exists() and draft.exists():
        raise ValueError('SERVER_ROUTE_RECOVERY')
    write(selected, key, old)
    if prior is None:
        config_file.unlink(missing_ok=True)
    else:
        write(config_file, key, prior)
    if target.exists():
        target.rename(draft)
    journal.unlink()
