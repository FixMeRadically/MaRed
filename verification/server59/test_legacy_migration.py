from pathlib import Path
from unittest import TestCase
from unittest.mock import patch

from first58 import dedicated74 as legacy, dedicated77 as recovery, legacy_migration as migration
from first58 import publication85, repair78
from first58.bridge67 import read
import test_dedicated77 as fixtures


class LegacyMigrationChecks(TestCase):
    def setUp(self):
        self.old = fixtures.Recovery77()
        self.old.setUp()
        self.addCleanup(self.old.doCleanups)
        self.old.recover()
        self.source, self.copy = self.old.root, self.old.target
        self.profile = self.copy / 'generations/server-0'
        self.modern = self.profile / '.genesis/server104'
        self.token = recovery.catalog(self.source, include_retired=False)['successorTicket']
        settings, self.key = legacy.settings(self.copy)
        self.enterContext(patch.object(migration, 'config', return_value=dict(settings, java='java')))
        self.enterContext(patch.object(legacy, 'java_call'))

    def move(self, token=None):
        return migration.promote(self.source, self.source, token or self.token, Path('java'))

    def test_moves_only_metadata_and_pins_the_generation_for_modern_launch(self):
        world = self.profile / 'world/level.dat'
        before = world.read_bytes()
        publication85.save(self.copy, False, 7200, 120)
        with self.assertRaisesRegex(ValueError, 'MIGRATION_REQUIRED'):
            migration.require_folder_owner(self.profile)
        self.assertEqual(self.move()['root'], str(self.profile))
        migration.require_folder_owner(self.profile)
        self.assertEqual(before, world.read_bytes())
        key = legacy.owner_key(self.modern)
        self.assertNotEqual(key, self.key)
        self.assertEqual((self.modern / 'publisher73/private.der').read_bytes(), b'private')
        self.assertEqual(read(self.modern / 'renew85.cfg', key)['ttl'], '7200')
        self.assertTrue((self.copy / 'started74').is_file())
        self.assertFalse((self.modern / 'start104').exists())

    def test_retry_after_sealing_legacy_owner_reuses_staged_metadata(self):
        with patch.object(migration.os, 'rename', side_effect=OSError('interrupted')):
            with self.assertRaises(OSError):
                self.move()
        self.assertTrue((self.copy / 'started74').is_file())
        with self.assertRaisesRegex(ValueError, 'MIGRATION_PENDING'):
            migration.require_folder_owner(self.profile)
        with patch.object(migration, 'setup_stage', side_effect=AssertionError('recreated stage')):
            self.move()
        migration.require_folder_owner(self.profile)

    def test_repeat_after_success_accepts_normal_world_changes(self):
        self.move()
        world = self.profile / 'world/level.dat'
        world.write_bytes(b'new save')
        self.assertEqual(self.move()['root'], str(self.profile))
        self.assertEqual(world.read_bytes(), b'new save')

    def test_selecting_the_registered_copy_recovers_its_signed_source(self):
        self.assertEqual(repair78.catalog_origin(self.copy), self.source)
        self.move()
        self.assertEqual(repair78.catalog_origin(self.copy), self.source)

    def test_changed_saved_profile_refuses_migration(self):
        (self.profile / 'world/level.dat').write_bytes(b'edited before migration')
        with self.assertRaisesRegex(ValueError, 'MIGRATION_PROFILE_CHANGED'):
            self.move()
        self.assertFalse((self.copy / 'started74').exists())
        self.assertFalse(self.modern.exists())

    def test_different_token_never_mutates_profile(self):
        with self.assertRaisesRegex(ValueError, 'SELECTION_CHANGED'):
            self.move('b'*64)
        self.assertFalse(self.modern.exists())

    def test_started_legacy_copy_needs_a_new_checkpoint(self):
        settings, _ = legacy.settings(self.copy)
        (self.copy / 'started74').write_text(settings['run'], encoding='ascii')
        with self.assertRaisesRegex(ValueError, 'MIGRATION_USED'):
            self.move()

    def test_never_overwrites_unrelated_folder_metadata(self):
        self.modern.mkdir(parents=True)
        unrelated = self.modern / 'keep'
        unrelated.touch()
        with self.assertRaisesRegex(ValueError, 'MIGRATION_DESTINATION'):
            self.move()
        self.assertTrue(unrelated.is_file())
        self.assertFalse((self.copy / 'started74').exists())
