from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace
from unittest import TestCase
from unittest.mock import patch
import hashlib
import json
import uuid

from first58 import automatic156, bootstrap76, control73, dedicated74, server_route, session61
from first58.bridge67 import body, read, write


class DeviceRollout(TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.candidate = self.root / 'candidate'
        self.candidate.mkdir()
        self.public = b'fixture publisher'
        (self.candidate / 'public.der').write_bytes(self.public)
        self.player = session61.offline_uuid('PlayerOne')
        self.config = dict(
            schema='73', authMode='DEVICE_OFFLINE', device='a'*64, secret='b'*64, archive='c'*64,
            signer=hashlib.sha256(self.public).hexdigest(), account=self.player, game='play.example.org:35565',
            endpoint='https://mods.example.org:8443/genesis/',
            **{name:str(uuid.uuid4()) for name in ('instance', 'round', 'client', 'ticket', 'release', 'distribution')})
        self.worker = SimpleNamespace(root=self.root, folder=self.root, r=dict(authMode='DEVICE_OFFLINE',candidate=str(self.candidate)),
            approved=dict(after={'demo.jar':'d'*64}), account=self.player, info=dict(release=self.config['release'],
            archiveSha256=self.config['archive'], distribution=self.config['distribution'], game=self.config['game'], endpoint=self.config['endpoint']))

    def test_network_offline_ports_need_capable_owner(self):
        settings = dict(auth='false', port='25565')
        self.assertFalse(dedicated74.published_port_matches(settings, self.config['game']))
        with self.assertRaisesRegex(ValueError, 'OFFLINE_CLIENT_ROLLOUT_UNAVAILABLE'):
            automatic156.initial_addresses(settings, self.config['game'], self.config['endpoint'])
        settings['deviceRollout'] = True
        self.assertTrue(dedicated74.published_port_matches(settings, self.config['game']))
        self.assertFalse(dedicated74.published_port_matches(settings, 'localhost:35565'))
        self.assertEqual(automatic156.initial_addresses(settings, self.config['game'], self.config['endpoint']),
                         (self.config['game'], self.config['endpoint']))
        self.assertEqual(automatic156.distribution_bind(settings, self.config['endpoint']), '0.0.0.0')
        self.assertEqual(automatic156.distribution_bind(settings, 'https://[2001:db8::2]:8443/'), '::')

    def test_private_gate_binds_publisher_and_device(self):
        gate = control73.Gate73(self.worker, body(self.config))
        self.assertEqual(gate.cfg, self.config)
        self.assertEqual(control73.device_binding(self.worker), {k:self.config[k] for k in ('device','signer')})

    def test_missing_or_different_identity_cannot_get_control(self):
        no_device = {k:v for k,v in self.config.items() if k!='device'}
        for value, reason in ((no_device,'CONTROL73_BINDING'),(dict(self.config, account=str(uuid.uuid4())), 'CONTROL73_BINDING'),
                              (dict(self.config, device='invalid'),'CONTROL73_CONFIG')):
            with self.subTest(reason=reason):
                with self.assertRaisesRegex(ValueError,reason):
                    control73.Gate73(self.worker,body(value))
        self.assertFalse((self.root/'control73.cfg').exists())

    def test_first_join_requires_ready_public_grant(self):
        with self.assertRaisesRegex(ValueError,'CONTROL73_DEVICE_REQUIRED'):
            bootstrap76.attach(self.worker,None)
        (self.candidate/'bootstrap76.cfg').write_text('fixture')
        for phase in ('TRANSITION','UNAVAILABLE'):
            gate = SimpleNamespace(prepare=lambda:None,expected={'phase':phase})
            with patch.object(bootstrap76,'Gate76',return_value=gate):
                with self.assertRaisesRegex(ValueError,'BOOTSTRAP76_UNAVAILABLE'):
                    bootstrap76.attach(self.worker,None)
        ready = SimpleNamespace(prepare=lambda:None,expected={'phase':'READY'})
        with patch.object(bootstrap76,'Gate76',return_value=ready):
            self.assertIs(bootstrap76.attach(self.worker,None),ready)

    def test_offline_mode_reuses_game_uuid_without_online_token(self):
        account=str(uuid.uuid4())
        args, player = session61.for_mode(['java','--uuid',account], dict(account=account,name='PlayerOne',
            accessToken='token-not-for-offline-launch',userType='msa'), 'DEVICE_OFFLINE')
        self.assertEqual(player, self.player)
        self.assertNotIn('token-not-for-offline-launch', args)
        self.assertEqual(args[args.index('--accessToken')+1], '0')


class RouteRecovery(TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.key = b'r'*32
        self.old = dict(schema='75',run=str(uuid.uuid4()),label='old',release=str(uuid.uuid4()))
        self.next = dict(self.old,label='new',release=str(uuid.uuid4()))
        self.prior = dict(public='old',endpoint='https://localhost:8443/')
        self.transport = dict(public='new',endpoint='https://mods.example.org:8443/')
        self.signed = dict(schema='1',label='new',before=json.dumps(self.old),after=json.dumps(self.next),
                           priorConfig=json.dumps(self.prior),nextConfig=json.dumps(self.transport))
        self.draft, self.target = server_route.paths(self.root, 'new')
        self.draft.parent.mkdir()
        self.target.parent.mkdir()

    def test_restore_from_each_interrupted_write(self):
        for step in range(4):
            with self.subTest(step=step):
                write(self.root/'route.pending',self.key,self.signed)
                write(self.root/'publication75',self.key,self.old if step<3 else self.next)
                write(self.root/'https78.cfg',self.key,self.prior if step<2 else self.transport)
                if self.draft.exists(): self.draft.rmdir()
                (self.draft if step==0 else self.target).mkdir()
                server_route.restore(self.root,self.key)
                self.assertEqual(read(self.root/'publication75',self.key),self.old)
                self.assertEqual(read(self.root/'https78.cfg',self.key),self.prior)
                self.assertTrue(self.draft.is_dir())
                self.assertFalse(self.target.exists())
                self.assertFalse((self.root/'route.pending').exists())
                server_route.restore(self.root,self.key)

    def test_recovery_leaves_superseding_publication_alone(self):
        third = dict(self.old,label='later')
        write(self.root/'route.pending',self.key,self.signed)
        write(self.root/'publication75',self.key,third)
        write(self.root/'https78.cfg',self.key,self.transport)
        self.target.mkdir()
        with self.assertRaisesRegex(ValueError,'SERVER_ROUTE_RECOVERY'):
            server_route.restore(self.root,self.key)
        self.assertEqual(read(self.root/'publication75',self.key),third)
        self.assertTrue(self.target.is_dir())
