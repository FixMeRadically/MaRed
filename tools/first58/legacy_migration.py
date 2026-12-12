"""Transfer an unused, registered recovery generation to the folder controller."""
from pathlib import Path
import os
import re
import secrets
import shutil
import tempfile

from . import dedicated74 as legacy, dedicated77 as recovery, https78, publication85, repair78
from .bridge67 import read, write
from .common import atomic, inventory, safe
from .inplace104 import config, root_for
from .install70 import files, policy

INTENT = 'migration77'
RECEIPT = 'imported77'
ID_FILES = {'public.der': 256, 'private.der': 256, 'identity83': 16384, 'counter79': 16384}


def binding(marker, profile):
    return dict(schema='77', legacyRun=marker['run'], ticket=marker['ticket'],
                generation=marker['generation'], profile=str(profile))


def read_intent(root, key, expected):
    plan = read(root / INTENT, key)
    if (set(plan) != expected.keys() | {'stage', 'seal'}
            or any(plan[k] != v for k, v in expected.items())
            or not re.fullmatch(r'\.migration77-[a-z0-9_]{8,64}', plan['stage'])
            or not re.fullmatch(r'[a-f0-9]{64}', plan['seal'])):
        raise ValueError('LEGACY_MIGRATION_BINDING')
    return plan


def verify_receipt(folder, expected):
    if not (folder / RECEIPT).is_file():
        raise ValueError('LEGACY_MIGRATION_PENDING')
    if read(folder / RECEIPT, legacy.owner_key(folder)) != expected:
        raise ValueError('LEGACY_MIGRATION_BINDING')


def require_folder_owner(profile):
    """Keep an existing generation under exactly one controller."""
    legacy_root = profile.parent.parent
    if profile.parent.name != 'generations' or not (legacy_root / 'owner75').is_file():
        return
    key = legacy.owner_key(legacy_root)
    if not (legacy_root / INTENT).is_file():
        raise ValueError('LEGACY_MIGRATION_REQUIRED')
    settings = legacy.read_legacy_settings(legacy_root, key)
    marker = read(legacy_root / 'recovery77', key)
    if (settings['run'] != marker.get('run')
            or profile.name != 'server-' + marker.get('generation', '')
            or not retired(legacy_root, settings['run'])):
        raise ValueError('LEGACY_MIGRATION_BINDING')
    expected = binding(marker, profile)
    read_intent(legacy_root, key, expected)
    verify_receipt(root_for(profile), expected)


def retired(root, run):
    path = safe(root / 'started74')
    if not path.exists():
        return False
    if not path.is_file():
        raise ValueError('LEGACY_MIGRATION_BINDING')
    with path.open('rb') as stream:
        if stream.read(37) != run.encode('ascii'):
            raise ValueError('LEGACY_MIGRATION_BINDING')
    return True


def check_profile(profile, level, marker):
    if (legacy.digest(legacy.tree(profile, level)) != marker['profile']
            or inventory(profile) != marker['inventory']):
        raise ValueError('LEGACY_MIGRATION_PROFILE_CHANGED')


def setup_stage(project, root, profile, stage, key, expected, settings, marker, java):
    runtime = config(profile, java)
    if any(runtime[field] != settings[field] for field in ('minecraft', 'neoforge', 'level', 'auth', 'bind', 'port')):
        raise ValueError('LEGACY_MIGRATION_RUNTIME')
    java = Path(runtime['java'])
    legacy.java_call(project, java, 'com.fixmer.genesis.technology.server.firstlaunch.FirstLaunchArtifacts',
                     'private', stage)
    modern = root_for(profile)
    publisher = stage / 'publisher73'
    publisher.mkdir(mode=0o700)
    for name, limit in ID_FILES.items():
        source = safe(root / 'publisher73' / name)
        if name in {'identity83', 'counter79'} and not source.exists():
            continue
        if not source.is_file():
            raise ValueError('LEGACY_MIGRATION_PUBLISHER')
        with source.open('rb') as stream:
            data = stream.read(limit + 1)
        if not 1 <= len(data) <= limit:
            raise ValueError('LEGACY_MIGRATION_PUBLISHER')
        atomic(publisher / name, data, new=True)
    if (publisher / 'identity83').is_file():
        legacy.java_call(project, java, 'com.fixmer.genesis.technology.server.remote.Publication83',
                         'identity', publisher)
    write(stage / RECEIPT, key, expected)
    (stage / 'logs').mkdir(mode=0o700)
    (stage / 'releases').mkdir(mode=0o700)
    if marker['release'] != 'none':
        label = legacy.label(marker['label'])
        pair = root / 'releases' / label
        copied = stage / 'releases' / label
        legacy.copy_tree(pair, copied, 'unused')
        info = legacy.core(project, java, 'verify-history', copied, publisher / 'public.der')
        if (info['release'] != marker['release'] or info['minecraft'] != settings['minecraft']
                or info['neoforge'] != settings['neoforge']
                or policy(profile / 'mods', copied / 'server.zip', info)['after'] != files(profile / 'mods')):
            raise ValueError('LEGACY_MIGRATION_RELEASE')
        write(stage / 'publication75', key, dict(schema='75', run=marker['run'], label=label,
                                                  release=marker['release']))
    _, _, tls = https78.load(root)
    if tls:
        public = Path(tls['public'])
        if marker['label'] != 'none' and public == root / 'releases' / marker['label'] / 'public':
            tls = dict(tls, public=str(modern / public.relative_to(root)))
        write(stage / 'https78.cfg', key, tls)
    if (root / 'renew85.cfg').is_file():
        write(stage / 'renew85.cfg', key, publication85.config(root))


def install_stage(stage, modern, legacy_root, run):
    safe(modern.parent).mkdir(mode=0o700, exist_ok=True)
    if modern.exists():
        raise ValueError('LEGACY_MIGRATION_DESTINATION')
    if not retired(legacy_root, run):
        atomic(legacy_root / 'started74', run.encode('ascii'), new=True)
    os.rename(stage, modern)


def promote(project, source, expected_ticket, java):
    source = safe(source)
    with recovery.owner_lease(source):
        source_key = legacy.owner_key(source)
        source_settings = legacy.read_legacy_settings(source, source_key)
        claim = repair78.checked_claim(source, source_settings, source_key, expected_ticket)
        root = repair78.target_root(source, claim)
        with recovery.owner_lease(root), recovery.publication_lease79(root):
            intent = safe(root / INTENT)
            settings, key, marker = repair78.read_binding(source, source_settings, claim, root,
                                                         verify_profile=not intent.exists())
            if repair78.registration(root, marker, key) != 'READY':
                raise ValueError('DEDICATED77_INCOMPLETE_RECOVERY')
            profile = safe(root / 'generations' / ('server-' + marker['generation']))
            modern = root_for(profile)
            expected = binding(marker, profile)
            plan = read_intent(root, key, expected) if intent.exists() else None
            result = dict(schema=104, root=str(profile), generation=int(marker['generation']),
                          release=marker['release'])
            if modern.exists():
                if plan is None:
                    raise ValueError('LEGACY_MIGRATION_DESTINATION')
                verify_receipt(modern, expected)
                if not retired(root, marker['run']):
                    raise ValueError('LEGACY_MIGRATION_BINDING')
                return result
            if (not plan and retired(root, marker['run'])) or any(root.glob('server-*.status')):
                raise ValueError('LEGACY_MIGRATION_USED')
            repair78.check_publisher(source, root, ('public.der', 'private.der'))
            with legacy.stopped_world(profile, settings['level'], create_lock=True):
                check_profile(profile, settings['level'], marker)
                if plan:
                    stage = safe(root / plan['stage'])
                    verify_receipt(stage, expected)
                    if legacy.digest(legacy.tree(stage, 'unused')) != plan['seal']:
                        raise ValueError('LEGACY_MIGRATION_STAGE_CHANGED')
                else:
                    stage = Path(tempfile.mkdtemp(prefix='.migration77-', dir=root))
                    published = False
                    try:
                        files_key = secrets.token_bytes(32)
                        atomic(stage / 'owner74.key', files_key, new=True)
                        setup_stage(project, root, profile, stage, files_key, expected, settings, marker, java)
                        seal = legacy.digest(legacy.tree(stage, 'unused'))
                        write(intent, key, dict(expected, stage=stage.name, seal=seal))
                        published = True
                    finally:
                        if not published and not intent.exists():
                            shutil.rmtree(stage)
                install_stage(stage, modern, root, marker['run'])
            return result
