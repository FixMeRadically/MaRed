import os
import subprocess
import sys
import tempfile
import time
import unittest
import uuid
from pathlib import Path
from textwrap import dedent
from unittest.mock import Mock, patch

from first58.bridge67 import read, write
from first58.inplace104 import config, root_for
from first58.linux_job import LinuxServerJob, boot_id, stopped


@unittest.skipUnless(sys.platform == 'linux', 'real Linux processes')
class LinuxServerProcesses(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory(prefix='Genesis Linux ё & ')
        self.addCleanup(directory.cleanup)
        self.server = Path(directory.name)
        self.root = root_for(self.server)
        self.key = b'k' * 32
        self.run = str(uuid.uuid4())
        self.launch = str(uuid.uuid4())
        channel = self.root / 'runs' / self.launch
        channel.mkdir(parents=True)
        (self.root / 'owner74.key').write_bytes(self.key)
        write(channel / 'launch104', self.key, dict(schema='104', run=self.run, launch=self.launch,
                                                  profile=str(self.server), generation='1'))
        self.env = dict(os.environ, GENESIS_INPLACE_LAUNCH=self.launch,
                        GENESIS_DEDICATED74_RUN=self.run, GENESIS_DEDICATED74_GENERATION='1')

    def start(self, code, *, argv=None):
        argv = argv or [sys.executable, '-B', '-c', dedent(code)]
        job = LinuxServerJob(argv, self.server, self.env, self.root / 'game.log')

        def cleanup():
            job.guard.stdin.close()
            job.guard.wait(timeout=12)
            job.guard.stdout.close()
        self.addCleanup(cleanup)
        return job

    def wait_for(self, observed):
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            value = observed()
            if value:
                return value
            time.sleep(.04)
        self.fail('timed out waiting for the server process fixture')

    def test_root_exit_does_not_release_live_descendant(self):
        job = self.start("""
            import subprocess, sys
            subprocess.Popen([sys.executable, '-c',
                "from pathlib import Path; import time; "
                "time.sleep(1.2); Path('leaf-finished').touch()"], start_new_session=True)
            sys.exit(7)
        """)
        self.wait_for(lambda: job.status()['rootExited'])
        self.assertEqual(job.status(), dict(active=1, rootExited=True, exitCode=7, logFailed=False))
        with self.assertRaisesRegex(ValueError, 'DIRECTORY_BUSY'), stopped(self.root, self.key):
            self.fail('lifetime lease opened before the detached leaf exited')
        self.wait_for(lambda: job.status()['active'] == 0)
        job.close()
        self.assertTrue((self.server / 'leaf-finished').exists())
        self.assertEqual(read(self.root / 'linux104', self.key)['phase'], 'EXITED')
        with stopped(self.root, self.key):
            self.assertEqual(job.status()['exitCode'], 7)

    def test_loss_of_controller_gracefully_stops_jvm_and_adopted_leaf(self):
        job = self.start("""
            import signal, subprocess, sys, time
            from pathlib import Path
            def save(*_):
                Path('root-saved').touch()
                sys.exit(0)
            signal.signal(signal.SIGTERM, save)
            leaf = ("import signal,sys,time; from pathlib import Path; "
                    "signal.signal(signal.SIGTERM, lambda *_: (Path('leaf-stopped').touch(), sys.exit(0))); "
                    "Path('leaf-ready').touch(); time.sleep(30)")
            subprocess.Popen([sys.executable, '-c', leaf], start_new_session=True)
            time.sleep(30)
        """)
        self.wait_for((self.server / 'leaf-ready').exists)
        job.guard.stdin.close()
        self.wait_for(lambda: job.status()['active'] == 0)
        job.close()
        self.assertTrue((self.server / 'root-saved').exists())
        self.assertTrue((self.server / 'leaf-stopped').exists())
        with stopped(self.root, self.key):
            self.assertEqual(job.status()['exitCode'], 0)

    def test_failed_exec_leaves_exit_evidence(self):
        job = self.start('', argv=[str(self.server / 'missing-java')])
        self.wait_for(lambda: job.status()['active'] == 0)
        job.close()
        self.assertEqual(job.status()['launchError'], 'SERVER104_LINUX_JAVA_START')
        with stopped(self.root, self.key):
            self.assertEqual(read(self.root / 'linux104', self.key)['phase'], 'EXITED')

    def test_unconfirmed_same_boot_and_invalid_signature_block_changes(self):
        record = dict(schema='104', run=self.run, launch=self.launch, boot=boot_id(), phase='ACTIVE')
        path = self.root / 'linux104'
        write(path, self.key, record)
        with self.assertRaisesRegex(ValueError, 'SCOPE_UNCONFIRMED'), stopped(self.root, self.key):
            self.fail('interrupted supervisor was treated as stopped')
        write(path, self.key, dict(record, boot=str(uuid.uuid4())))
        with stopped(self.root, self.key):
            pass
        write(path, b'x' * 32, dict(record, phase='EXITED'))
        with self.assertRaisesRegex(ValueError, 'SCOPE_UNCONFIRMED'), stopped(self.root, self.key):
            self.fail('an unauthenticated exit was accepted')

    def test_neoforge_unix_arguments_and_java_symlink(self):
        java = self.server / 'jdk/bin/java'
        java.parent.mkdir(parents=True)
        java.touch()
        link = self.server / 'java'
        link.symlink_to(java)
        (self.server / 'eula.txt').write_text('eula=true\n')
        (self.server / 'user_jvm_args.txt').write_text('-Xmx1G\n')
        for version in ('21.1.264', '21.1.265'):
            args = self.server / 'libraries/net/neoforged/neoforge' / version / 'unix_args.txt'
            args.parent.mkdir(parents=True)
            args.write_text('--launchTarget forgeserver\n')
        shell = self.server / 'run.sh'
        shell.write_text('#!/bin/sh\n# java @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.264/unix_args.txt\n'
                         'java @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.265/unix_args.txt "$@"\n')
        original = shell.read_bytes()
        with patch('first58.batch124.subprocess.run', return_value=Mock(
                returncode=0, stdout='', stderr='openjdk version "21.0.12"')) as probe:
            result = config(self.server, link)
            self.assertEqual(result['argv'], [str(java), '@user_jvm_args.txt',
                             '@libraries/net/neoforged/neoforge/21.1.265/unix_args.txt', 'nogui'])
            self.assertEqual(shell.read_bytes(), original)
            self.assertEqual(probe.call_args.args[0], [str(java), '-version'])
            shell.unlink()
            with self.assertRaisesRegex(ValueError, 'ONE_NEOFORGE_RUNTIME'):
                config(self.server, link)
