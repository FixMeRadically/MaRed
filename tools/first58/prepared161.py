"""Recover a stopped owner's mod transaction under the same locks as startup."""
import re
import socket
import sys
import time
from contextlib import ExitStack

from .bridge67 import read, write
from .changes104 import Changes104
from .common import inventory_digest, safe
from .folder118 import ROLLOUT_REVIEWS, recover118, recovery_pending
from .inplace104 import identity, lease, old, review_required
from .linux_job import stopped as stopped_process

LOCKS = ('start104.lock', 'owner104.lock', 'game104.lock', 'prepare118.lock')


def cancel(server, app, java):
    """Legacy CLI entry point retained for stopped profiles and older installers."""
    server, app, java = map(safe, (server, app, java))
    root, key = identity(server)
    with ExitStack() as stack:
        for name in LOCKS:
            stack.enter_context(lease(root / name))
        stack.enter_context(stopped_process(root,key))
        props = old.properties(server)
        level = props['level-name']
        if not re.fullmatch(r'[A-Za-z0-9_-]{1,80}', level) or level.lower() in {'mods', 'config', 'libraries', '.genesis'}:
            raise ValueError('SERVER104_WORLD_NAME')
        stack.enter_context(old.stopped_world(server, level))
        bind = props['server-ip'].strip()
        if bind and not re.fullmatch(r'[0-9a-fA-F:.]+', bind):
            raise ValueError('SERVER107_BIND_REVIEW')
        port = int(props['server-port'])
        if not 1 <= port <= 65535:
            raise ValueError('SERVER107_PORT')
        sock = stack.enter_context(socket.socket(socket.AF_INET6 if ':' in bind else socket.AF_INET))
        if sys.platform == 'win32':
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        sock.bind((bind or '0.0.0.0', port))
        return recover_stopped(server, app, java, root, key, level)


def recover_stopped(server, app, java, root, key, level, *, reviewed=False):
    review = root / 'review104'
    reason = None
    if review.exists():
        record = read(review, key)
        if record.get('schema') != '104':
            raise ValueError('SERVER105_REVIEW_RECORD')
        reason = record.get('reason')

    if recovery_pending(root, key):
        outcome = recover118(app, server, java, locked_level=level, reviewed=reviewed)
        mark_stopped(root, key)
        if reason in ROLLOUT_REVIEWS:
            review.unlink(missing_ok=True)
        return outcome

    changes = Changes104(server, root, key)
    loaded = changes.load()
    if not loaded:
        return 'NO_PENDING_CHANGE'
    if (root / 'control73/active73').exists():
        raise ValueError('RECOVERY_ROUND_REQUIRES_REVIEW')
    record, plan, folder = loaded
    phase = record['phase']
    if phase == 'COMMITTED':
        changes.clear_terminal()
        return 'COMMITTED_FINALIZED'
    if reason == 'WORLD_MAY_HAVE_CHANGED' or interrupted_world_opened(root, key, plan):
        review_required(root, key, 'WORLD_MAY_HAVE_CHANGED')
        raise ValueError('SERVER104_WORLD_MAY_HAVE_CHANGED')
    if phase == 'PREPARED':
        if reason and reason not in ROLLOUT_REVIEWS:
            raise ValueError('RECOVERY_OTHER_REVIEW_REQUIRED')
        if changes.inventory() != plan['before']:
            raise ValueError('RECOVERY_MODS_CHANGED')
        archive = folder / 'review104-before-cancel'
        if reason and archive.exists():
            raise ValueError('RECOVERY_REVIEW_ARCHIVE_EXISTS')
        changes.restore()
        changes.finish(False)
        if reason:
            # Preserve the original operator marker with the retired plan.
            review.rename(archive)
        return 'PREPARED_CANCELLED'
    review_required(root, key, 'INTERRUPTED_CHANGE')
    if phase != 'RESTORED':
        changes.restore()
    changes.finish(False)
    raise ValueError('SERVER104_INTERRUPTED_CHANGE_RESTORED')


def mark_stopped(root, key):
    state = root / 'state104'
    if state.exists():
        current = read(state, key)
        if current.get('schema') == '104' and current.get('run') == read(root / 'owner104', key).get('run'):
            write(state, key, dict(current, phase='STOPPED', error='', busy='false', updated=str(int(time.time() * 1000))))


def interrupted_world_opened(root, key, plan):
    """Match a legacy local update's last launch to the staged target inventory."""
    state_path = root / 'state104'
    if not state_path.exists():
        return False
    state = read(state_path, key)
    launch, generation = state.get('launch', ''), state.get('generation', '')
    if not re.fullmatch(r'[0-9a-f-]{36}', launch) or not re.fullmatch(r'[1-9][0-9]{0,8}', generation):
        return False
    channel = root / 'runs' / launch
    world = channel / 'world104'
    ready = channel / 'ready104'
    if not world.exists() and not ready.exists():
        return False
    session = read(channel / f'server-{generation}.session', key)
    return (session.get('schema') == '74' and session.get('run') == state.get('run')
            and session.get('generation') == generation
            and session.get('inventory') == inventory_digest(plan['after']))
