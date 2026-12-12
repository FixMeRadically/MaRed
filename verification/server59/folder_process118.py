"""Cross-language folder104 -> signed pair -> real control journal -> Changes104 -> target READY.
The game/Windows Job/save callbacks below are explicit fixtures, not Minecraft certification.
"""
from pathlib import Path
import argparse,contextlib,importlib.util,json,os,shutil,socket,subprocess,sys,tempfile,threading,time,uuid,zipfile
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/'tools'))
from first58.inplace104 import Owner104,request,root_for
from first58.folder118 import initialize,settings118
from first58.bridge67 import read,write
from first58.common import inventory,sha
from first58 import automatic156,https78,publication83

def main():
 modes=('apply','device-offline','cancel','changed','client-only','crash','world-crash','interrupted','prepared-stop','once','staged-tamper','install-timeout','auto-grace','expired-offers','empty-offer',
        'client-only-interrupted','client-only-ready-lost','partial-apply','client-only-return-lost',
        'autonomous-wait','autonomous-cancel','autonomous-once','autonomous-resume',
        'autonomous-crash-queue','autonomous-restart','autonomous-interrupted-offer','autonomous-verified-empty')
 p=argparse.ArgumentParser();p.add_argument('--java',required=True);p.add_argument('--classpath-file',type=Path,required=True);p.add_argument('--mode',choices=modes);a=p.parse_args();cp=os.pathsep.join(json.loads(a.classpath_file.read_text()));checks=0
 def ok(x):
  nonlocal checks
  checks+=1
  if not x:raise AssertionError('folder118 check '+str(checks))
 def call(action,base):subprocess.run([a.java,'-cp',cp,'com.fixmer.genesis.technology.server.remote.FolderChecks118',action,str(base)],check=True,timeout=30)
 def archive_core(app):
  # Use an actual compiled core JAR; never let fixture process discover project classes accidentally.
  target=app/'runtime/core.jar';target.parent.mkdir(parents=True)
  with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED) as z:
   for item in cp.split(os.pathsep):
    path=Path(item)
    if path.is_dir():
     for file in path.rglob('*.class'):
      name=str(file.relative_to(path)).replace(os.sep,'/')
      if name.startswith('com/fixmer/genesis/technology/') and name not in z.namelist():z.write(file,name)
    elif path.suffix=='.jar':
     with zipfile.ZipFile(path) as source:
      for name in source.namelist():
       if name.startswith('com/fixmer/genesis/technology/') and name.endswith('.class') and name not in z.namelist():z.writestr(name,source.read(name))
  return target
 for mode in (a.mode,) if a.mode else modes:
  with tempfile.TemporaryDirectory(prefix='Genesis folder118 ') as tmp:
   base=Path(tmp);server=base/'server';server.mkdir();(server/'mods').mkdir();(server/'world').mkdir();(server/'world/level.dat').write_bytes(b'world remains in exactly this directory');(server/'server.properties').write_text('level-name=world\nserver-port=25565\nserver-ip=\nonline-mode=false\n');root=root_for(server);root.mkdir(parents=True);key=b'k'*32;(root/'owner74.key').write_bytes(key);app=base/'app';app.mkdir();archive_core(app)
   c=dict(argv=['game-is-a-fixture'],java=str(Path(a.java).resolve()),neoforge='21.1.264',minecraft='1.21.1',level='world',port='25565',bind='',auth='false')
   client_only=mode in {'client-only','client-only-interrupted','client-only-ready-lost','client-only-return-lost'}
   device_offline=mode=='device-offline'
   spec=importlib.util.spec_from_file_location('folder118_launcher',Path(__file__).resolve().parents[2]/'tools/server104.py')
   launcher=importlib.util.module_from_spec(spec);spec.loader.exec_module(launcher)
   def recover(*,reviewed=False):
    with socket.socket() as sock:
     sock.bind(('127.0.0.1',0));port=str(sock.getsockname()[1])
    configured=dict(c,bind='127.0.0.1',port=port)
    with patch.object(launcher,'config',return_value=configured):
     if not reviewed:return launcher.recover_prepared(server,app,Path(a.java))
     with patch.object(sys,'argv',['server104.py',str(app),'acknowledge',str(server),'--java',a.java]):launcher.main()
   class Job:
    def __init__(self,channel,g):self.channel=channel;self.g=g;self.dead=False;self.done=set()
    def status(self):
     file=self.channel/f'server-{self.g}.command'
     if file.exists():
      d=read(file,key)
      if d['request'] not in self.done:
       self.done.add(d['request']);phase='COMMAND_ACCEPTED'
       if d['action']=='QUIESCE':phase='QUIESCED'
       if d['action'] in {'SHUTDOWN','SAVE_STOP','RESTART125'}:phase='STOPPED_SAVED';self.dead=True
       write(self.channel/f'server-{self.g}.status',key,{k:d[k] for k in ('schema','run','generation','inventory','sequence','request','round')}|dict(phase=phase,at=str(int(time.time()*1000))))
     return dict(rootExited=self.dead,active=0 if self.dead else 1,exitCode=0 if self.dead else None,logFailed=False)
    def close(self):ok(self.dead)
   starts=[]
   def factory(argv,cwd,env,log):
    channel=root/'runs'/env['GENESIS_INPLACE_LAUNCH'];g=int(env['GENESIS_DEDICATED74_GENERATION']);session=read(channel/f'server-{g}.session',key);starts.append(g)
    if g==2 and mode in {'crash','world-crash'}:
     if mode=='world-crash':write(channel/'world104',key,dict(schema='104',run=session['run'],launch=channel.name,generation=str(g),phase='WORLD_OPENING'))
     job=Job(channel,g);job.dead=True;return job
    write(channel/f'server-{g}.status',key,{k:session[k] for k in ('schema','run','generation','inventory')}|dict(sequence='0',request=str(uuid.UUID(int=0)),phase='READY',round='none',at=str(int(time.time()*1000))))
    return Job(channel,g)
   with patch('first58.inplace104.config',return_value=c),patch('first58.inplace104.old.stopped_world',side_effect=lambda *args,**kwargs:contextlib.nullcontext()):
    o=Owner104(server,app,Path(a.java),factory);o.rollout118=initialize(o);f=o.rollout118
    try:
     call('setup-device-offline' if device_offline else 'setup-client-only' if client_only else 'setup-partial' if mode=='partial-apply' else 'setup',base);o.generation=0;o.start_game();ok(starts==[1]);ok(settings118(root,key)['profile']==str(server));old=(server/'mods/demo.jar').read_bytes();world=(server/'world/level.dat').read_bytes()
     old_inventory=inventory(server)
     if mode=='expired-offers':call('expire-offers',base)
     f.stage('r1',True);ok(read(root/'publication75',key)['label']=='r1')
     if mode=='expired-offers':
      try:f.handle('STAGE_AUTO','r2');raise AssertionError('expired candidate was staged')
      except ValueError as error:ok(str(error)=='REMOTE_OFFER_EXPIRED')
      ok(f.pending is None and read(root/'publication75',key)['label']=='r1')
      identity=root/'publisher73';releases=root/'releases'
      expired=publication83.verify_pair(app,root,releases/'r2',identity/'public.der',f.checkpoint,historical=True)
      job=str(uuid.uuid4())
      automatic156.store(root,key,job,dict(schema='156',job=job,run=o.run,phase='READY',label='r2',release=expired['release']))
      ok(automatic156.renew_ready_offer(app,root,job))
      made=automatic156.load(root,key,job)
      renewed=publication83.verify_pair(app,root,releases/made['label'],identity/'public.der',f.checkpoint)
      ok(renewed['release']==made['release'] and renewed['parent']==expired['release'])
      ok(renewed['files']==expired['files'])
      ok(inventory(server)==o.expected and (server/'world/level.dat').read_bytes()==world)
      continue
     tls={k:'' for k in https78.FIELDS};tls.update(schema='78',run=o.run,revision=str(uuid.uuid4()),enabled='true',public=str(root/'releases/r1/public'),cert=str(base/'cert'),key=str(base/'private'),bind='0.0.0.0' if device_offline else '127.0.0.1',port='8443',endpoint='https://mods.example.org:8443/' if device_offline else 'https://localhost:8443/',expires=str(int(time.time()*1000)+3600000));tls.update({k:'a'*64 for k in ('certSha','keySha','publicSeal','fingerprint')});write(root/'https78.cfg',key,tls);write(root/'https78.status',key,dict(schema='78',run=o.run,at=str(int(time.time()*1000)),state='RUNNING_TLS',code='',revision=tls['revision'],endpoint=tls['endpoint'],fingerprint=tls['fingerprint']))
     # The game/save fixtures do not own a real HTTPS port. Transport has its own TLS regression.
     def probe_fixture(project,java,action,endpoint,publisher,bind,fingerprint):
      assert action=='probe-owner' and bind==tls['bind'] and fingerprint==tls['fingerprint']
      info=https78.public_info(project,java,root/'releases/r2/public')
      return dict(release=info['release'],signer=sha(publisher,256),archive=info['archive'][7:-4])
     if mode=='autonomous-verified-empty':call('presence-0',base)
     with patch.object(https78,'java_check',side_effect=probe_fixture):
      o.request_id=str(uuid.uuid4())
      if mode=='auto-grace':f.handle('STAGE_AUTO','r2')
      elif mode=='once':f.handle('STAGE_ONCE','r2')
      elif mode in {'autonomous-once','autonomous-resume','autonomous-crash-queue'}:f.handle('STAGE_ONCE_WAIT','r2')
      elif mode.startswith('autonomous-'):f.handle('STAGE_AUTO_WAIT','r2')
      else:f.stage('r2')
     ok((server/'world/level.dat').read_bytes()==world);ok(f.pending['clientOnly']==client_only);ok((server/'mods/demo.jar').read_bytes()==old if not client_only else o.changes.load() is None)
     if mode.startswith('autonomous-'):
      first_command=f.pending['offerCommand']
      original_change=o.changes.load()[0]
      f.https.tick=lambda:None
      if mode=='autonomous-verified-empty':
       ok(first_command is None and not (o.channel/'server-1.command').exists())
      else:
       call('offer-result-empty',base)
       ok(f.tick())
      waiting=read(root/'rollout118',key)
      ok(waiting['offerState']=='WAITING_PLAYERS' and waiting['stageRequest']==o.request_id)
      ok(read(root/'publication75',key)['label']=='r1')
      f.heartbeat()
      ok(read(root/'bootstrap76.local',key)['phase']=='READY')
      call('presence-0',base)
      f.next=0;ok(f.tick())
      if first_command:ok(read(o.channel/'server-1.command',key)==first_command)
      else:ok(not (o.channel/'server-1.command').exists())
      if mode=='autonomous-cancel':
       f.handle('CANCEL','r2')
       ok(f.pending is None and o.changes.load() is None)
       ok(read(root/'publication75',key)['label']=='r1')
       ok(read(root/'rollout118',key)['phase']=='CANCELLED')
       ok(inventory(server)==old_inventory and starts==[1])
       continue
      if mode=='autonomous-restart':
       ok(request(server,'RESTART')['phase']=='QUEUED')
       ok(o.receive()=='RESTART' and o.change_generation(f,'RESTART'))
       ok(starts==[1,2] and f.pending is None)
       paused=read(root/'rollout118',key)
       ok(paused['phase']=='RESTORED' and json.loads(paused['queuedOffer'])['applyMode']=='PERSISTENT')
       ok(f.tick())
       resumed=read(root/'rollout118',key)
       ok(resumed['offerState']=='WAITING_PLAYERS' and resumed['run']==waiting['run'])
       ok(resumed['stageRequest']==waiting['stageRequest'] and resumed['release']==waiting['release'])
       ok(f.pending['source']==2 and not f.pending['once'] and f.pending['autoCommit'])
       ok(not (o.channel/'server-2.command').exists() and inventory(server)==old_inventory)
       f.handle('CANCEL','r2')
       ok(read(root/'rollout118',key)['phase']=='CANCELLED' and o.changes.load() is None)
       o.stop_game()
       continue
      if mode in {'autonomous-resume','autonomous-crash-queue'}:
       if mode=='autonomous-resume':
        ok(request(server,'SHUTDOWN')['phase']=='QUEUED')
        ok(o.receive()=='SHUTDOWN' and not o.change_generation(f,'SHUTDOWN'))
        paused=read(root/'rollout118',key)
        ok(o.phase=='STOPPED' and not o.error and paused['phase']=='RESTORED')
        ok(json.loads(paused['queuedOffer'])['stageRequest']==waiting['stageRequest'])
       else:
        # The JVM saved, but the owner disappeared before retiring its prepared plan.
        o.stop_game()
        ok(read(root/'rollout118',key)['phase']=='PREPARED')
       f.close()
       old_run=o.run
       ok(recover()==('NO_PENDING_CHANGE' if mode=='autonomous-resume' else 'PRIOR_RESTORED'))
       o=Owner104(server,app,Path(a.java),factory);o.rollout118=initialize(o);f=o.rollout118
       o.bootstrap=lambda:None
       ok(o.start_initial_game() and o.run!=old_run and starts==[1,1])
       f.https.tick=lambda:None
       ok(f.tick())
       resumed=read(root/'rollout118',key)
       ok(resumed.get('offerState')=='WAITING_PLAYERS' and resumed['run']==o.run)
       ok(resumed['stageRequest']==waiting['stageRequest'] and resumed['release']==waiting['release'])
       ok(f.pending['once'] and f.pending['autoCommit'])
       ok(inventory(server)==old_inventory and not (o.channel/'server-1.command').exists())
       ok(read(root/'publication75',key)['label']=='r1')
       original_change=o.changes.load()[0]
       first_command=None
       tls=read(root/'https78.cfg',key)
       write(root/'https78.status',key,dict(schema='78',run=o.run,at=str(int(time.time()*1000)),state='RUNNING_TLS',code='',revision=tls['revision'],endpoint=tls['endpoint'],fingerprint=tls['fingerprint']))
       call('presence-0',base)
      presence=o.channel/'server-1.presence'
      write(presence,key,dict(read(presence,key),generation='2',players='1'))
      f.next=0
      try:f.tick();raise AssertionError('Presence from another generation was accepted')
      except ValueError as error:ok(str(error)=='FOLDER118_PRESENCE_BINDING')
      if first_command:ok(read(o.channel/'server-1.command',key)==first_command)
      else:ok(not (o.channel/'server-1.command').exists())
      call('presence-1',base)
      f.next=0
      with patch.object(https78,'java_check',side_effect=probe_fixture):
       ok(f.tick())
      offered=read(root/'rollout118',key)
      ok(offered['release']==waiting['release'] and offered['stageRequest']==waiting['stageRequest'])
      ok(offered['offerState']=='OFFERING' and read(root/'publication75',key)['label']=='r2')
      ok(first_command is None or f.pending['offerCommand']['request']!=first_command['request'])
      ok(o.changes.load()[0]==original_change and (server/'world/level.dat').read_bytes()==world)
      ok(not (root/'trial171').exists())
      if mode=='autonomous-interrupted-offer':
       call('consent',base)
       ok((root/'control73/active73').is_file())
       o.stop_game();f.close()
       ok(recover()=='PRIOR_RESTORED')
       resolved=read(root/'rollout118',key)
       ok(resolved['phase']=='RESTORED' and 'queuedOffer' not in resolved)
       ok(not (root/'control73/active73').exists() and inventory(server)==old_inventory)
       continue
     if mode=='empty-offer':
      refused=f.pending['offerCommand'];release=f.pending['info']['release']
      f.https.tick=lambda:None
      call('offer-result-stale',base);ok(f.tick());ok(f.pending is not None)
      result=o.channel/'server-1.offer-result';saved=result.read_bytes();result.write_bytes(saved+b'tampered')
      try:f.offer_refusal();raise AssertionError('tampered result was accepted')
      except ValueError:ok(True)
      call('offer-result-empty',base);f.next=0;ok(f.tick());ok(f.pending is None)
      event=read(root/'rollout118',key)
      ok(event['phase']=='CANCELLED' and event['reason']=='REMOTE72_NO_PLAYERS')
      ok(event['stageRequest']==o.request_id and event['release']==release)
      ok(read(root/'publication75',key)['label']=='r1' and o.changes.load() is None)
      ok(read(o.channel/'server-1.command',key)==refused)
      ok(starts==[1] and (server/'world/level.dat').read_bytes()==world and (server/'mods/demo.jar').read_bytes()==old)
      with patch.object(https78,'java_check',side_effect=probe_fixture):f.handle('STAGE_AUTO','r2')
      ok(f.offer_refusal()=='' and f.pending['offerCommand']['request']!=refused['request'])
      f.https.tick=lambda:None
      call('consent',base);f.next=0;ok(f.tick());ok(f.state['accepted']==3 and f.state['prepared']==3)
      continue
     call('consent-device' if device_offline else 'consent',base)
     if mode=='cancel':
      call('cancel',base);f.https.tick=lambda:None;ok(f.tick());ok(f.pending is None);ok(read(root/'publication75',key)['label']=='r1');ok((server/'mods/demo.jar').read_bytes()==old);continue
     if mode=='client-only-interrupted':
      o.stop_game();f.close()
      ok(not (root/'change104').exists() and read(root/'rollout118',key)['phase']=='PREPARED')
      binding=root/'rollout118.binding';record=read(binding,key);record.pop('level');write(binding,key,record)
      journal=read(root/'rollout118',key);journal.pop('recovery');journal['binding']=sha(binding,16384)
      write(root/'rollout118',key,journal)
      ok(recover()=='PRIOR_RESTORED');ok(recover()=='NO_PENDING_CHANGE')
      ok(read(root/'publication75',key)['label']=='r1' and not (root/'control73/active73').exists())
      ok(inventory(server)==old_inventory and (server/'world/level.dat').read_bytes()==world)
      continue
     if mode=='staged-tamper':
      transaction=o.changes.load();(transaction[2]/'after/demo.jar').write_bytes(b'changed after preview')
      try:f.verify_pending();raise AssertionError('changed staged bytes accepted')
      except ValueError as failed:ok(str(failed)=='FOLDER118_ARTIFACT_CHANGED')
      continue
     if mode=='changed':
      (server/'mods/demo.jar').write_bytes(b'foreign edit');
      try:f.verify_pending();raise AssertionError('foreign edits accepted')
      except ValueError:ok(True)
      call('unprepared',base);continue
     if mode in {'auto-grace','autonomous-wait','autonomous-verified-empty'}:
      ok(f.pending.get('autoCommit') is True)
      command=f.command
      def auto_command(action,*args,**kwargs):
       if action=='COMMIT':call('commit',base)
       return command(action,*args,**kwargs)
      f.https.tick=lambda:None
      f.next=0
      with patch.object(f,'command',side_effect=auto_command) as sent:
       ok(f.tick());ok(any(c.args[0]=='COMMIT' for c in sent.call_args_list))
      f.next=0
      with patch('first58.folder118.INSTALL_WINDOW',2):
       ok(f.tick())
      ok(starts==[1,2]);ok(f.target_ready());ok(not f.state['admission'])
      with f.lock:call('install',base)
      end=time.monotonic()+15
      while not (f.fresh() and f.state.get('admission')):
       if time.monotonic()>end:raise AssertionError('admission did not open after client installation')
       time.sleep(.1)
      ok(f.state['installed']==3)
      continue
     call('commit',base);f.state=f.tool('inspect',root);f.at=time.monotonic()
     if mode in {'once','autonomous-once','autonomous-resume','autonomous-crash-queue'}:
      ok(f.activate())
      trial=read(root/'trial171',key)
      payload=root/'changes'/trial['change']
      ok((payload/'before/demo.jar').is_file())
      ok(trial['original']=='world' and o.c['level']==trial['trial'])
      copied=server/trial['trial']/'level.dat'
      ok(copied.read_bytes()==world and (server/'mods/demo.jar').read_bytes()!=old)
      copied.write_bytes(b'only the trial copy was changed')
      o.stop_game()
      o.restore_trial()
      ok(not (root/'trial171').exists() and o.changes.load() is None)
      ok(not (payload/'before').exists() and (payload/'plan.json').is_file())
      ok(read(root/'publication75',key)['label']==trial['returnLabel'])
      ok(o.c['level']=='world' and 'level-name=world' in (server/'server.properties').read_text())
      ok((server/'mods/demo.jar').read_bytes()==old and (server/'world/level.dat').read_bytes()==world)
      continue
     if mode=='install-timeout':
      with patch('first58.folder118.INSTALL_WINDOW',0):
       ok(f.activate())
      ok(starts==[1,2]);ok(f.pending is None);ok(o.changes.load() is None)
      ok((server/'mods/demo.jar').read_bytes()==old);ok((server/'world/level.dat').read_bytes()==world)
      ok(read(root/'publication75',key)['label']=='r1')
      ok(read(root/'rollout118',key)['phase']=='RESTORED')
      ok(not (root/'control73/active73').exists());ok(o.phase=='RUNNING' and not o.busy)
      continue
     if mode=='prepared-stop':
      o.receive=lambda:'SHUTDOWN'
      ok(not f.activate());ok(o.all_exited());f.close()
      # Owner and game leases have been released. No new world was opened.
      with socket.socket() as port:
       port.bind(('127.0.0.1',0))
       available=port.getsockname()[1]
      (server/'server.properties').write_text(f'level-name=world\nserver-port={available}\nserver-ip=127.0.0.1\nonline-mode=false\n')
      from first58.prepared161 import cancel
      cancel(server,app,a.java)
      ok(o.changes.load() is None and not (root/'control73/active73').exists())
      ok(read(root/'publication75',key)['label']=='r1')
      ok(read(root/'rollout118',key)['phase']=='RESTORED')
      ok((server/'mods/demo.jar').read_bytes()==old and (server/'world/level.dat').read_bytes()==world)
      continue
     if mode=='interrupted':
      o.receive=lambda:'SHUTDOWN'
      ok(not f.activate());ok(o.all_exited());f.close()
      recovered=Owner104(server,app,Path(a.java),factory);recovered.rollout118=initialize(recovered);recovered.bootstrap=lambda:None
      try:
       ok(recovered.start_initial_game());ok(recovered.phase=='RUNNING');ok(starts==[1,1]);ok((server/'mods/demo.jar').read_bytes()==old)
       ok(read(root/'rollout118',key)['phase']=='RESTORED');ok(read(root/'publication75',key)['label']=='r1');ok(not (root/'prepared74').exists())
       recovered.stop_game()
      finally:recovered.rollout118.close()
      continue
     if mode in {'client-only-ready-lost','client-only-return-lost','partial-apply'}:
      class SimulatedDeath(BaseException):pass
      if mode=='partial-apply':
       def interrupted_apply():
        record,_,backup=o.changes.load();o.changes.phase(record,'APPLYING')
        shutil.copyfile(backup/'after/demo.jar',server/'mods/demo.jar')
        raise SimulatedDeath
       patcher=patch.object(o.changes,'apply',side_effect=interrupted_apply)
      else:
       event=f.event
       def event_cut(phase,**fields):
        if phase==('RESTORED' if mode=='client-only-return-lost' else 'ACTIVE_UPDATED'):
         raise SimulatedDeath
        return event(phase,**fields)
       patcher=patch.object(f,'event',side_effect=event_cut)
      pump=patch.object(f,'start_pump') if mode=='client-only-return-lost' else contextlib.nullcontext()
      with patcher,pump,patch('first58.folder118.INSTALL_WINDOW',0 if mode=='client-only-return-lost' else 30):
       try:f.activate();raise AssertionError('the fault injection did not run')
       except SimulatedDeath:pass
      if o.job:o.job.dead=True;o.reap()
      f.close()
      recorded=read(root/'rollout118',key)
      if mode=='client-only-ready-lost':
       ok(recorded['phase']=='STARTING_TARGET' and recorded['targetLaunch']==o.launch)
       # READY is retained even if the live status receipt has since been overwritten.
       (o.channel/'server-2.status').unlink()
       proof=o.channel/'ready104';saved=proof.read_bytes();proof.write_bytes(saved+b'invalid')
       try:recover();raise AssertionError('modified launch receipt was accepted')
       except ValueError as error:ok(str(error)=='FOLDER118_RECOVERY_RECORD')
       ok(read(root/'rollout118',key)['phase']=='STARTING_TARGET' and inventory(server)==old_inventory)
       proof.unlink()
       write(root/'rollout118',key,dict(recorded,phase='ACTIVE_UPDATED'))
       verified=f.tool('recovery-plan',server,'AUTO')
       ok(verified['action']=='KEEP_TARGET')
       write(root/'rollout118',key,recorded)
       proof.write_bytes(saved)
      elif mode=='client-only-return-lost':ok(recorded['phase']=='RETURNING_PRIOR' and o.generation==2)
      else:
       ok(recorded['phase']=='APPLYING_TARGET' and 'targetLaunch' not in recorded)
       ok(inventory(server) not in {old_inventory,f.pending['new']} and o.changes.load()[0]['phase']=='APPLYING')
       foreign=server/'mods/foreign.jar';shutil.copyfile(server/'mods/demo.jar',foreign)
       mixed=inventory(server)
       try:recover();raise AssertionError('unexpected mod was overwritten')
       except ValueError as error:ok(str(error)=='SERVER104_FOREIGN_MOD_CHANGE')
       ok(foreign.exists() and inventory(server)==mixed)
       foreign.unlink()
      expected='TARGET_RETAINED' if mode=='client-only-ready-lost' else 'PRIOR_RESTORED'
      ok(recover()==expected);ok(recover()=='NO_PENDING_CHANGE')
      ok(read(root/'publication75',key)['label']==('r2' if expected=='TARGET_RETAINED' else 'r1'))
      ok(o.changes.load() is None and inventory(server)==old_inventory and not (root/'control73/active73').exists())
      ok((server/'world/level.dat').read_bytes()==world)
      continue
     errors=[]
     def install_after_delegation():
      try:
       end=time.monotonic()+20
       while not f.fence:
        if time.monotonic()>end:raise AssertionError('no captured fence')
        time.sleep(.05)
       with f.lock:call('install',base)
      except Exception as failed:errors.append(failed)
     t=threading.Thread(target=install_after_delegation);t.start()
     if mode in {'crash','world-crash'}:
      try:f.activate();raise AssertionError('crash accepted')
      except ValueError as failed:restored=f.failed(failed)
      t.join(30);ok(not errors);ok(not (root/'admission82.local').exists())
      if mode=='crash':ok(restored);ok(starts==[1,2,3]);ok((server/'mods/demo.jar').read_bytes()==old);ok(read(root/'rollout118',key)['phase']=='RESTORED')
      else:
       ok(not restored);ok(o.phase=='RECOVERY_REQUIRED');ok((root/'review104').exists());ok(starts==[1,2])
       current=inventory(server)
       try:recover();raise AssertionError('automatic recovery accepted a world opening')
       except ValueError as error:ok(str(error)=='FOLDER118_RECOVERY_WORLD_OPEN')
       ok(inventory(server)==current and o.changes.load() is not None)
       ok(read(root/'review104',key)['reason']=='FOLDER118_RECOVERY_WORLD_OPEN')
       recover(reviewed=True)
       ok(inventory(server)==current and o.changes.load() is None)
       ok(read(root/'publication75',key)['label']=='r2' and not (root/'review104').exists())
       ok((server/'world/level.dat').read_bytes()==world and recover()=='NO_PENDING_CHANGE')
      continue
     ok(f.activate());t.join(30);ok(not errors);ok(starts==[1,2]);ok((server/'world/level.dat').read_bytes()==world);ok(not (root/'generations').exists());ok(f.target_ready());ok(o.changes.load() is None)
     end=time.monotonic()+15
     while not (f.fresh() and f.state.get('admission')):
      if time.monotonic()>end:raise AssertionError('admission missing '+str(f.error))
      o.report();time.sleep(.1)
     ok(f.state['installed']==3 and f.state['needed']==1);end=time.monotonic()+5
     while not (root/'admission82.local').is_file():
      if time.monotonic()>end:raise AssertionError('no local admission')
      o.report();time.sleep(.1)
     ok(True);call("publish",base);ok((root/"bootstrap76.state").is_file());ok(any((root/"control73/public").glob("*.ready82")))
     payload=root/'changes'/f.pending['change'] if not client_only else None
     if payload:ok((payload/'before/demo.jar').is_file())
     with f.lock:call('joined',base)
     time.sleep(1.2);f.finish();ok(f.pending is None);ok(read(root/'rollout118',key)['phase']=='CLOSED')
     if payload:ok(not (payload/'before').exists() and not (payload/'after').exists() and (payload/'plan.json').is_file())
    finally:
     f.close()
 print('Folder118 actual pair/Ed25519/HMAC/immutable-fence/CAS/source-channel/three-member/archive-apply checks passed:',checks,'; TLS readiness, game/save and native Job are explicit fixtures; no Minecraft/Windows runtime.')
if __name__=='__main__':main()
