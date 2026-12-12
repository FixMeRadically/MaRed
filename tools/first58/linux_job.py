"""Own a Linux server's JVM and reap its descendants, including after owner exit."""
import contextlib
import ctypes
import json
import os
import re
import selectors
import signal
import subprocess
import sys
import threading
import time
import uuid
from pathlib import Path

from .bridge67 import read, write
from .common import safe

LEASE = 'linux104.lock'
RECORD = 'linux104'
UNCONFIRMED = 'SERVER104_LINUX_SCOPE_UNCONFIRMED'
SAVE_SECONDS = 120
LOG_BYTES = 8 * 1024 * 1024


def boot_id():
    return str(uuid.UUID(Path('/proc/sys/kernel/random/boot_id').read_text(encoding='ascii').strip()))


def verify_stopped(root, key):
    path = safe(root / RECORD)
    if not path.exists():
        return
    try:
        record = read(path, key)
        if (set(record) != {'schema', 'run', 'launch', 'boot', 'phase'}
                or record['schema'] != '104' or record['phase'] not in {'ACTIVE', 'EXITED'}
                or any(str(uuid.UUID(record[name])) != record[name] for name in ('boot', 'run', 'launch'))):
            raise ValueError(UNCONFIRMED)
        if record['phase'] == 'ACTIVE' and record['boot'] == boot_id():
            raise ValueError(UNCONFIRMED)
    except (OSError, ValueError) as error:
        raise ValueError(UNCONFIRMED) from error


@contextlib.contextmanager
def stopped(root, key):
    if sys.platform != 'linux':
        yield
        return
    from .inplace104 import lease
    with contextlib.ExitStack() as locks:
        try:
            locks.enter_context(lease(root / LEASE))
        except BlockingIOError as live:
            raise ValueError('SERVER105_DIRECTORY_BUSY') from live
        verify_stopped(root, key)
        yield


class LinuxServerJob:
    """Pipe closure requests shutdown. Only the subreaper can attest an empty process tree."""

    def __init__(self, argv, cwd, env, log):
        tools = Path(__file__).resolve().parents[1]
        bootstrap = ("import runpy, sys; sys.path.insert(0, sys.argv.pop(1)); "
                     "runpy.run_module('first58.linux_job', run_name='__main__')")
        self.guard = subprocess.Popen(
            [sys.executable, '-I', '-B', '-c', bootstrap, str(tools), str(log), *argv],
            cwd=cwd, env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL, bufsize=0, start_new_session=True,
        )
        self.buffer = b''
        self.state = dict(active=1, rootExited=False, exitCode=None, logFailed=False)
        self.eof = False
        os.set_blocking(self.guard.stdout.fileno(), False)

    def status(self):
        if not self.eof:
            try:
                data = os.read(self.guard.stdout.fileno(), 4096)
            except BlockingIOError:
                data = None
            if data == b'':
                self.eof = True
            elif data:
                self.buffer += data
                while b'\n' in self.buffer:
                    row, self.buffer = self.buffer.split(b'\n', 1)
                    self.state = json.loads(row)
        if self.eof and self.state['active']:
            raise ValueError(UNCONFIRMED)
        return self.state.copy()

    def close(self):
        self.guard.stdin.close()
        self.guard.stdout.close()
        self.guard.wait(timeout=5)
        self.eof = True


def send(state):
    try:
        print(json.dumps(state, separators=(',', ':')), flush=True)
    except BrokenPipeError:
        pass


def drain(pipe, output, failed):
    remaining = LOG_BYTES
    with pipe:
        for data in iter(lambda: pipe.read(65536), b''):
            if remaining:
                try:
                    written = output.write(data[:remaining])
                    remaining -= written
                except OSError:
                    remaining = 0
                    failed.set()


def children():
    try:
        yield from map(int, Path('/proc/thread-self/children').read_text(encoding='ascii').split())
        return
    except FileNotFoundError:
        pass
    # Some distributions build procfs without the optional per-thread children file.
    parent = str(os.getpid()).encode('ascii')
    for entry in Path('/proc').iterdir():
        if entry.name.isdecimal():
            try:
                fields = (entry / 'stat').read_bytes().rsplit(b') ', 1)[-1].split()
            except (FileNotFoundError, ProcessLookupError, PermissionError):
                continue
            if len(fields) >= 2 and fields[1] == parent:
                yield int(entry.name)


def stop_children(sig, notified):
    # Check direct parentage before signalling. An unreaped child's PID cannot be recycled.
    for pid in children():
        if (pid, sig) in notified:
            continue
        try:
            if os.waitid(os.P_PID, pid, os.WEXITED | os.WNOHANG | os.WNOWAIT) is None:
                os.kill(pid, sig)
                notified.add((pid, sig))
        except (ChildProcessError, ProcessLookupError):
            continue


def wait_tree(game, log_failed, stop_requested):
    result = dict(active=1, rootExited=False, exitCode=None, logFailed=False)
    notified = set()
    deadline = None
    with selectors.DefaultSelector() as control:
        control.register(sys.stdin.fileno(), selectors.EVENT_READ)
        while True:
            try:
                pid, status = os.waitpid(-1, os.WNOHANG)
            except ChildProcessError:
                return dict(result, active=0, logFailed=log_failed.is_set())
            if pid:
                notified.discard((pid, signal.SIGTERM))
                notified.discard((pid, signal.SIGKILL))
                if pid == game.pid:
                    game.returncode = os.waitstatus_to_exitcode(status)
                    result.update(rootExited=True, exitCode=game.returncode)
                    send(result)
                continue
            if log_failed.is_set() and not result['logFailed']:
                result['logFailed'] = True
                send(result)
            if deadline is None:
                if stop_requested.is_set() or (control.select(.1) and not os.read(sys.stdin.fileno(), 1)):
                    deadline = time.monotonic() + SAVE_SECONDS
            else:
                stop_children(signal.SIGTERM if time.monotonic() < deadline else signal.SIGKILL, notified)
                time.sleep(.1)


def supervise(log, argv):
    # Linux reparents orphaned grandchildren to this process, even after setsid().
    pr_set_child_subreaper = 36
    libc = ctypes.CDLL(None, use_errno=True)
    if libc.prctl(pr_set_child_subreaper, 1, 0, 0, 0) != 0:
        raise ValueError('SERVER104_LINUX_SUBREAPER')

    from .inplace104 import identity, old
    server = Path.cwd()
    root, key = identity(server)
    launch = str(uuid.UUID(os.environ['GENESIS_INPLACE_LAUNCH']))
    run = str(uuid.UUID(os.environ['GENESIS_DEDICATED74_RUN']))
    generation = os.environ['GENESIS_DEDICATED74_GENERATION']
    channel = root / 'runs' / launch
    if read(channel / 'launch104', key) != dict(
            schema='104', profile=str(server), run=run, launch=launch, generation=generation):
        raise ValueError('SERVER104_LINUX_LAUNCH_BINDING')

    stop_requested = threading.Event()
    for sig in (signal.SIGTERM, signal.SIGINT):
        signal.signal(sig, lambda *_: stop_requested.set())
    with stopped(root, key), safe(log).open('xb', buffering=0) as output:
        old.validate_argv(argv, server, allow_bootstrap106=True)
        record = dict(schema='104', run=run, launch=launch, boot=boot_id(), phase='ACTIVE')
        write(root / RECORD, key, record)
        try:
            game = subprocess.Popen(argv, cwd=server, stdin=subprocess.DEVNULL,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        except OSError:
            status = dict(active=0, rootExited=True, exitCode=1, logFailed=False,
                          launchError='SERVER104_LINUX_JAVA_START')
        else:
            failed = threading.Event()
            reader = threading.Thread(target=drain, args=(game.stdout, output, failed), daemon=True)
            reader.start()
            status = wait_tree(game, failed, stop_requested)
            reader.join(timeout=2)
            status['logFailed'] = failed.is_set() or reader.is_alive()
        write(root / RECORD, key, dict(record, phase='EXITED'))
    # The exclusive lifetime lease has already been released.
    send(status)


def main():
    try:
        supervise(Path(sys.argv[1]), sys.argv[2:])
    except Exception as error:
        # If a launch is recorded as ACTIVE, lack of an EXITED message remains an unknown tree.
        root = Path.cwd() / '.genesis/server104'
        try:
            with safe(root / 'owner74.key').open('rb') as secret:
                verify_stopped(root, secret.read(33))
        except (OSError, ValueError):
            return 1
        code = str(error)
        if not re.fullmatch(r'SERVER[0-9]+_[A-Z0-9_]{1,80}', code):
            code = 'SERVER104_LINUX_SUPERVISOR'
        send(dict(active=0, rootExited=True, exitCode=1, logFailed=False, launchError=code))
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
