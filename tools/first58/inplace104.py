"""Server-folder owner. Restarts and mod changes wait for the game process tree to exit."""
from pathlib import Path
import contextlib,hashlib,json,os,re,secrets,socket,subprocess,sys,time,uuid,zipfile
from .common import safe,sha,atomic,json_read,json_write,inventory,inventory_digest
from .bridge67 import read,verify,write
from .changes104 import Changes104
from . import dedicated74 as old,access88,trial171
from .batch124 import WindowsServerJob124,java21,batch
from .linux_job import LinuxServerJob,stopped as stopped_process

@contextlib.contextmanager
def lease(path):
 path=safe(path);stream=path.open('a+b')
 try:
  if path.stat().st_size==0:stream.write(b'0');stream.flush()
  stream.seek(0)
  if os.name=='nt':
   import msvcrt
   msvcrt.locking(stream.fileno(),msvcrt.LK_NBLCK,1)
  else:
   import fcntl
   fcntl.lockf(stream,fcntl.LOCK_EX|fcntl.LOCK_NB,1)
  yield
 finally:
  stream.close()

def root_for(server):return safe(server)/'.genesis/server104'
def identity(server):
 server=safe(server);root=root_for(server)
 with safe(root/'owner74.key').open('rb') as stream:key=stream.read(33)
 if len(key)!=32:raise ValueError('SERVER104_KEY')
 return root,key

def review_required(root,key,reason):
 path=root/'review104'
 if path.exists():
  if read(path,key).get('schema')!='104':raise ValueError('SERVER105_REVIEW_RECORD')
 else:write(path,key,dict(schema='104',reason=reason))

def java_path(path):
 # Linux installations normally expose Java through /usr/bin/java or a JDK symlink.
 return safe(Path(path).resolve() if sys.platform=='linux' else path)

def runtime_args(server,windows):
 filename='win_args.txt' if windows else 'unix_args.txt'
 folder=safe(server/'libraries/net/neoforged/neoforge')
 installed=[p for p in folder.glob('21.1.*/'+filename) if re.fullmatch(r'21\.1\.[0-9]+',p.parent.name)]
 script=safe(server/('run.bat' if windows else 'run.sh'))
 if len(installed)>1 and script.is_file():
  with script.open('rb') as source:raw=source.read(65537)
  if len(raw)>65536:raise ValueError('SERVER104_ONE_NEOFORGE_RUNTIME')
  text=raw.decode('utf-8-sig',errors='replace')
  if windows:
   text='\n'.join(line for line in text.splitlines() if not re.match(r'(?i)^\s*(?:@?rem(?:\s|$)|::)',line))
   pattern=r'libraries[/\\]net[/\\]neoforged[/\\]neoforge[/\\](21\.1\.[0-9]+)[/\\]win_args\.txt'
  else:
   pattern=(r'(?m)^\s*(?:exec\s+)?(?:java|"\$\{?JAVA_HOME\}?/bin/java")\s+@user_jvm_args\.txt'
            r'\s+@libraries/net/neoforged/neoforge/(21\.1\.[0-9]+)/unix_args\.txt(?:\s|$)')
  selected=set(re.findall(pattern,text))
  if len(selected)!=1:raise ValueError('SERVER104_ONE_NEOFORGE_RUNTIME')
  installed=[p for p in installed if p.parent.name in selected]
 if len(installed)!=1:raise ValueError('SERVER104_ONE_NEOFORGE_RUNTIME')
 return safe(installed[0])

def config(server,java):
 if sys.platform not in {'win32','linux'}:raise ValueError('SERVER104_HOST_PLATFORM_UNSUPPORTED')
 windows=sys.platform=='win32'
 executable='java.exe' if windows else 'java'
 server=safe(server);java=java_path(java)
 if not server.is_dir() or java.name.lower()!=executable or not java.is_file():raise ValueError('SERVER104_SERVER_OR_JAVA')
 if not (server/'eula.txt').is_file() or not re.search(r'(?m)^\s*eula\s*=\s*true\s*$',(server/'eula.txt').read_text(encoding='utf-8-sig')):raise ValueError('SERVER104_ACCEPT_EULA')
 java=java21(java,executable)
 args=runtime_args(server,windows)
 p=old.properties(server) if (server/'server.properties').exists() else {'level-name':'world','server-port':'25565','server-ip':'','online-mode':'true'}
 if not re.fullmatch('[A-Za-z0-9_-]{1,80}',p['level-name']) or p['level-name'].lower() in {'mods','config','libraries','.genesis'}:raise ValueError('SERVER104_WORLD_NAME')
 argv=[str(java)]
 if (server/'user_jvm_args.txt').exists():argv.append('@user_jvm_args.txt')
 argv.append('@'+args.relative_to(server).as_posix())
 old.validate_argv(argv,server,allow_bootstrap106=True)
 launch=batch(server,args.parent.name) if windows else dict(argv=[*argv,'nogui'])
 return dict(**launch,java_argv=argv,java=str(java),neoforge=args.parent.name,minecraft='1.21.1',level=p['level-name'],port=p['server-port'],bind=p['server-ip'],auth=p['online-mode'])

def current(server):
 root,key=identity(server)
 if not (root/'state104').exists():return {'phase':'STOPPED'}
 d=read(root/'state104',key);owner=read(root/'owner104',key)
 if d.get('schema')!='104' or d.get('run')!=owner.get('run') or owner.get('profile')!=str(safe(server)):raise ValueError('SERVER104_STATE_BINDING')
 if d['phase'] not in {'STOPPED','FAILED','RECOVERY_REQUIRED','BOOTSTRAP_FAILED_RESTORED'} and abs(int(time.time()*1000)-int(d['updated']))>10000:d=dict(d,phase='OWNER_UNAVAILABLE')
 return d

def request(server,action):
 if action not in {'RESTART','SHUTDOWN'}:raise ValueError('SERVER104_ACTION')
 root,key=identity(server);d=current(server)
 if d['phase'] not in {'RUNNING','STARTING','WAITING_FOR_STOP'} or d['busy']=='true' and action!='SHUTDOWN':raise ValueError('SERVER104_BUSY_OR_STOPPED')
 with lease(root/'submit75.lock'):
  oldreq=read(root/'request74',key) if (root/'request74').exists() else None
  ack=read(root/'request74.ack',key) if (root/'request74.ack').exists() else {}
  if oldreq and oldreq.get('request')!=ack.get('request'):raise ValueError('SERVER104_REQUEST_PENDING')
  write(root/'request74',key,dict(schema='75',run=d['run'],generation=d['generation'],request=str(uuid.uuid4()),action=action,label='r1'))
 return {'phase':'QUEUED','action':action}

class Owner104:
 def __init__(self,server,app,java,job_factory=None):
  self.server=safe(server);self.app=safe(app);self.root=root_for(server);self.c=config(server,java);self.key=identity(self.server)[1];self.run=str(uuid.uuid4());self.job=None;self.channel=None;self.launch='';self.generation=0;self.sequence=0;self.phase='STARTING';self.error='';self.busy=False;self.seen=set();self.changes=Changes104(self.server,self.root,self.key);self.expected='';self.last_receipt=None;self.shutdown=False;self.last_request=b'';self.last_report=None;self.last_report_at=0;self.request_id='';self.request_result=''
  self.job_factory=job_factory or (LinuxServerJob if sys.platform=='linux' else WindowsServerJob124)
  from .server_history import ServerHistory
  self.history104=ServerHistory(self.server,self.root,self.key)
  self.pending_ack=None
  # A new owner may preserve signed role assignments, but old run-bound permits must expire.
  subjects=''
  if (self.root/'access88.state').exists():
   prior=read(self.root/'access88.state',self.key);oldmarker=read(self.root/'owner88',self.key)
   if prior.get('run')!=oldmarker.get('run') or prior.get('schema')!='88':raise ValueError('SERVER104_OLD_POLICY')
   access88.state(self.root,self.key,prior['run']);subjects=prior['subjects']
  write(self.root/'owner104',self.key,dict(schema='104',run=self.run,profile=str(self.server)))
  for version in (75,88,103,115,152,153):write(self.root/f'owner{version}',self.key,dict(schema=str(version),run=self.run))
  from .maop113 import controller
  controller(self.root,self.key,self.run)
  write(self.root/'access88.state',self.key,dict(schema='88',run=self.run,revision='0',subjects=subjects,sequence='0',audit=''))
  for p in ['request74','request74.ack']:(self.root/p).unlink(missing_ok=True)
  (self.root/'runs').mkdir(exist_ok=True);(self.root/'logs').mkdir(exist_ok=True)
 def report(self,phase=None,error=None):
  if phase:self.phase=phase
  if error is not None:self.error=error
  fingerprint=(self.phase,self.error,self.generation,self.busy,self.launch,self.request_id,self.request_result);clock=time.monotonic()
  if fingerprint==self.last_report and clock-self.last_report_at<1:return
  if self.last_report is None or fingerprint!=self.last_report:print(json.dumps(dict(event='server105',phase=self.phase,error=self.error,generation=self.generation,launch=self.launch),ensure_ascii=False),flush=True)
  now=str(int(time.time()*1000));write(self.root/'state104',self.key,dict(schema='104',run=self.run,phase=self.phase,generation=str(self.generation),updated=now,busy=str(self.busy).lower(),error=self.error,launch=self.launch,request=self.request_id,requestResult=self.request_result,launchMode='BAT' if 'batchSha' in self.c else 'JAVA'))
  rollout=getattr(self,'rollout118',None)
  target_ready=rollout.target_status_ready() if rollout else False
  nativephase={'RUNNING':('ACTIVE_UPDATED' if rollout and rollout.target else 'ACTIVE_BASELINE'),'STOPPED':'STOPPED_SAVED','STOPPING':'SAVING_OLD_SERVER','RESTARTING':'STARTING_NEW_SERVER'}.get(self.phase,self.phase)
  write(self.root/'view75',self.key,dict(schema='75',run=self.run,generation=str(self.generation),phase=nativephase,updated=now,ready=str(self.phase=='RUNNING').lower(),control=json.dumps(rollout.view(target_ready),separators=(',',':')) if rollout else '{}',delta='{}',history='[]',failureCode=self.error,failureStage='',reason='',busy=str(self.busy).lower()))
  try:json_write(self.root/'logs/status.json',dict(phase=self.phase,error=self.error,generation=self.generation,launch=self.launch,server=str(self.server),launchMode='BAT' if 'batchSha' in self.c else 'JAVA'))
  except OSError:pass # Diagnostic output cannot invalidate signed owner state.
  if self.last_report is None or fingerprint[:3]!=self.last_report[:3]:
   history=getattr(self,'history104',None)
   if history:history.append('SERVER',self.phase,self.generation,reason=self.error)
  self.last_report=fingerprint;self.last_report_at=clock
  if rollout:
   try:rollout.heartbeat(target_ready)
   except Exception:self.error='FOLDER118_PUBLICATION_UNAVAILABLE'
 def world_idle(self):
  return old.stopped_world(self.server,self.c['level'])
 def all_exited(self):
  if self.job is None:return True
  d=self.job.status();return d['rootExited'] and d['active']==0
 def reap(self):
  if not self.all_exited():raise ValueError('SERVER104_GAME_STILL_ACTIVE')
  if self.job:self.job.close();self.job=None
 def bootstrap(self):
  candidate=safe(self.app/'mared.jar')
  with zipfile.ZipFile(candidate) as z:
   if 'com/fixmer/mared/technology/server/firstlaunch/InPlaceWorld104.class' not in z.namelist():raise ValueError('SERVER104_BOOTSTRAP_VERSION')
  self.changes.inventory()
  existing=[]
  for p in (self.server/'mods').glob('*.jar'):
   with zipfile.ZipFile(p) as z:
    if 'com/fixmer/mared/Mared.class' in z.namelist():existing.append(p)
  if len(existing)>1:raise ValueError('SERVER104_DUPLICATE_GENESIS')
  name=existing[0].name if existing else 'mared-genesis.jar'
  self.changes.stage({name:candidate},approval=self.changes.approve(self.changes.review({name:candidate})))
  if self.changes.load():self.changes.apply()
 def start_game(self, *, before_spawn=None):
  self.reap();self.generation+=1
  if self.generation>999999999:raise ValueError('SERVER104_COUNTER_LIMIT')
  self.seen.clear();self.launch=str(uuid.uuid4());self.sequence=0;self.last_receipt=None;self.channel=self.root/'runs'/self.launch;self.channel.mkdir();self.expected=inventory_digest(self.changes.inventory())
  c=dict(schema='74',run=self.run,generation=str(self.generation),inventory=self.expected,minecraft=self.c['minecraft'],neoforge=self.c['neoforge'],auth=self.c['auth'],bind=self.c['bind'],port=self.c['port'])
  write(self.channel/f'server-{self.generation}.session',self.key,c);write(self.channel/'launch104',self.key,dict(schema='104',run=self.run,launch=self.launch,generation=str(self.generation),profile=str(self.server)))
  (self.root/'channels118').mkdir(exist_ok=True)
  write(self.root/'channels118'/str(self.generation),self.key,dict(schema='118',run=self.run,generation=str(self.generation),launch=self.launch,profile=str(self.server)))
  if before_spawn:
   before_spawn(self.launch)
  env=old.environment(self.c['java'],self.server);env.update(GENESIS_DEDICATED74_ROOT=str(self.root),GENESIS_DEDICATED74_RUN=self.run,GENESIS_DEDICATED74_GENERATION=str(self.generation),GENESIS_DEDICATED75_VERSION='75',GENESIS_INPLACE_VERSION='104',GENESIS_INPLACE_LAUNCH=self.launch)
  if 'batchSha' in self.c:env.update(GENESIS_SERVER_BATCH124=self.c['batchSha'],GENESIS_SERVER_NEO124=self.c['neoforge'],NoDefaultCurrentDirectoryInExePath='1')
  self.report('STARTING');self.job=self.job_factory(self.c['argv'],self.server,env,self.root/'logs'/('server-'+self.launch+'.log'));deadline=time.monotonic()+180
  while time.monotonic()<deadline:
   d=self.receipt()
   native=self.job.status()
   if native.get('launchError'):raise ValueError(native['launchError'])
   if d and d['phase']=='READY' and d['sequence']=='0':
    if inventory(self.server)!=self.expected:raise ValueError('SERVER104_MODS_CHANGED_DURING_START')
    if native['rootExited'] or native.get('logFailed'):raise ValueError('SERVER104_STARTUP_EXIT')
    write(self.channel/'ready104',self.key,dict(schema='104',run=self.run,launch=self.launch,
        generation=str(self.generation),inventory=self.expected,phase='READY'))
    if self.changes.load():self.changes.finish(True)
    self.report('RUNNING');return
   if d and d['phase']=='ERROR':raise ValueError('SERVER104_RUNTIME_ERROR')
   if native['rootExited'] and native['active']==0:
    final=self.receipt()
    if final and final['phase']=='ERROR':raise ValueError('SERVER104_RUNTIME_ERROR')
    raise ValueError('SERVER104_STARTUP_EXIT')
   if native.get('logFailed'):raise ValueError('SERVER104_STARTUP_EXIT')
   self.report();time.sleep(.25)
  raise ValueError('SERVER104_STARTUP_TIMEOUT')
 def receipt(self):
  if not self.channel:return None
  p=self.channel/f'server-{self.generation}.status'
  if not p.exists():return None
  d=read(p,self.key)
  if set(d)!={'schema','run','generation','inventory','sequence','request','phase','round','at'} or any(d[k]!=v for k,v in {'schema':'74','run':self.run,'generation':str(self.generation),'inventory':self.expected}.items()):raise ValueError('SERVER104_RECEIPT_BINDING')
  if d['phase'] not in {'READY','SAVED','STOPPED_SAVED','STOPPED','ERROR','COMMAND_ACCEPTED','QUIESCED'}:raise ValueError('SERVER104_RECEIPT_PHASE')
  self.last_receipt=d;return d
 def stop_game(self,action="SHUTDOWN",round_id=None):
  if self.job is None:return
  if self.all_exited():raise ValueError('SERVER104_EXIT_WITHOUT_SAVE')
  if action not in {'SHUTDOWN','SAVE_STOP','RESTART125'}:raise ValueError('FOLDER118_STOP_ACTION')
  self.sequence+=1;nonce=str(uuid.uuid4());round_id=round_id or str(uuid.uuid4());cmd=dict(schema='74',run=self.run,generation=str(self.generation),inventory=self.expected,sequence=str(self.sequence),request=nonce,action=action,round=round_id,label='r1');write(self.channel/f'server-{self.generation}.command',self.key,cmd);deadline=time.monotonic()+120;self.report('STOPPING')
  while time.monotonic()<deadline:
   d=self.receipt()
   if self.all_exited():
    # The final receipt can be published between the previous read and process exit.
    def final_receipt(value):
     return value and value['phase']=='STOPPED_SAVED' and all(value[k]==cmd[k] for k in ('sequence','request','round','inventory'))
    if not final_receipt(d):d=self.receipt()
    if not final_receipt(d) or self.job.status()['exitCode']!=0:raise ValueError('SERVER104_SAVE_UNCONFIRMED')
    self.reap();return
   self.report();time.sleep(.2)
  raise ValueError('SERVER104_SAVE_TIMEOUT')
 def send_request_ack(self):
  raw,packet,rejection=self.pending_ack
  if rejection is None and self.phase=='WAITING_FOR_STOP' and packet['action']!='SHUTDOWN':
   rejection=ValueError('SERVER104_GAME_STILL_ACTIVE')
   self.pending_ack=(raw,packet,rejection)
  try:write(self.root/'request74.ack',self.key,dict(schema='75',run=self.run,request=packet['request']))
  except OSError as error:
   if rejection is None and 'permit88' in packet:
    self.pending_ack=(raw,packet,ValueError('SERVER104_REMOTE_ACK_EXPIRED'))
   raise access88.AccessBusy88('SERVER104_ACK_RETRY') from error
  self.pending_ack=None
  self.last_request=raw
  self.request_id=packet['request']
  self.request_result='ACCEPTED' if rejection is None else 'REJECTED'
  if rejection is not None:raise rejection
  self.request_label118=packet['label']
  if packet['action']=='APPLY115':self.update_request115=dict(packet)
  return packet['action']
 def receive(self):
  if self.pending_ack is not None:return self.send_request_ack()
  p=self.root/'request74'
  if not p.exists():return None
  with safe(p).open('rb') as stream:raw=stream.read(16385)
  if len(raw)>16384:raise ValueError('SERVER105_REQUEST_LIMIT')
  if raw==self.last_request:return None
  d=verify(self.key,raw)
  if d.get('action')=='APPLY115':
   from .update115 import packet
   packet(d) # exact local-only schema: a network permit or extra field is refused
  elif set(d) not in ({'schema','run','generation','request','action','label'},{'schema','run','generation','request','action','label','permit88'}) or d.get('schema')!='75' or d.get('action') not in ({'RESTART','SHUTDOWN'}|(__import__('first58.folder118',fromlist=['ACTIONS']).ACTIONS if getattr(self,'rollout118',None) else set())) or not re.fullmatch('[A-Za-z0-9_-]{1,40}',d.get('label','')) or str(uuid.UUID(d['request']))!=d['request'] or uuid.UUID(d['request']).int==0:raise ValueError('SERVER104_REQUEST')
  rejection=None
  if d.get('run')!=self.run or d.get('generation')!=str(self.generation) or d['request'] in self.seen:
   rejection=ValueError('SERVER104_STALE_REQUEST')
  elif len(self.seen)>=8192 and d['action']!='SHUTDOWN':
   rejection=ValueError('SERVER104_REQUEST_LIMIT')
  elif self.phase=='WAITING_FOR_STOP' and d['action']!='SHUTDOWN':
   rejection=ValueError('SERVER104_GAME_STILL_ACTIVE')
  elif getattr(self,'rollout118',None) and self.rollout118.pending and d['action'] in {'RESTART','APPLY115','PUBLISH_BASELINE','PUBLISH_ROUTE'} and not (d['action']=='RESTART' and (trial171.running(self.root) or self.rollout118.awaiting_players())):
   rejection=ValueError('FOLDER118_UPDATE_ACTIVE')
  else:
   try:access88.consume(self.root,self.key,self.run,d)
   except access88.AccessBusy88:raise
   except ValueError as error:rejection=error
  if rejection is None:self.seen.add(d['request'])
  self.pending_ack=(raw,d,rejection)
  return self.send_request_ack()

 def restore_trial(self):
  self.reap()
  f=self.rollout118
  f.stop.set()
  if f.thread:
   f.thread.join(20)
   if f.thread.is_alive():raise ValueError('FOLDER118_PUMP_BUSY')
   f.thread=None
  with lease(self.root/'game104.lock'):
   self.c['level']=trial171.restore(self.server,self.root,self.key,self.app,self.c['java'])
  self.expected=inventory(self.server)
  f.pending=f.fence=f.state=None
  f.target=f.closing=False
  f.baseline_binding=None
  f.phase118='CLOSED'

 def run_loop(self):
    """Own a generation until confirmed exit or a deliberate stop."""
    try:
        if not self.start_initial_game():
            return
    except Exception as error:
        self.startup_failed(error)
        raise

    rollout = getattr(self, 'rollout118', None)
    if rollout:
        from .folder118 import ACTIONS as rollout_actions
    else:
        rollout_actions = ()
    while not self.all_exited():
        action = self.next_action()
        if action in rollout_actions:
            self.run_rollout_command(rollout, action)
        elif action in ('SHUTDOWN', 'RESTART'):
            if not self.change_generation(rollout, action):
                return
        else:
            if rollout and not self.advance_rollout(rollout):
                return
            if action == 'APPLY115' and not self.run_legacy_update():
                return
        self.report()
        time.sleep(.25)

    code = self.job.status()['exitCode'] if self.job else 0
    self.reap()
    if self.return_trial_if_needed():
        self.report('STOPPED' if code == 0 else 'FAILED',
                    '' if code == 0 else 'SERVER104_UNEXPECTED_EXIT')

 def start_initial_game(self):
    with lease(self.root / 'game104.lock'), stopped_process(self.root,self.key), self.world_idle():
        review = self.root / 'review104'
        from .folder118 import recovery_pending
        if (self.root/'change104').exists() or recovery_pending(self.root,self.key):
            from .prepared161 import recover_stopped
            try:
                with lease(self.root/'prepare118.lock'):
                    recover_stopped(self.server,self.app,self.c['java'],self.root,self.key,self.c['level'])
            except (OSError,ValueError,subprocess.SubprocessError) as failed:
                self.report('RECOVERY_REQUIRED',error_code(failed))
                return False
        if review.exists():
            self.report('RECOVERY_REQUIRED', 'SERVER104_REVIEW_REQUIRED')
            return False
        self.bootstrap()
    self.start_game()
    return True

 def startup_failed(self, error):
    reason = error_code(error)
    self.report('FAILED', reason)
    self.hold_live(reason)
    # Startup timers do not establish process or world ownership.
    pending = self.changes.load() if self.all_exited() else None
    if not pending or pending[0]['phase'] == 'COMMITTED':
        return
    world_opened = self.channel and (self.channel / 'world104').exists()
    self.reap()
    if world_opened:
        review_required(self.root, self.key, 'WORLD_MAY_HAVE_CHANGED')
        self.report('RECOVERY_REQUIRED', 'SERVER104_WORLD_MAY_HAVE_CHANGED')
        return
    with lease(self.root / 'game104.lock'), stopped_process(self.root,self.key), self.world_idle():
        if pending[0]['phase'] != 'RESTORED':
            self.changes.restore()
        self.changes.finish(False)
    self.report('BOOTSTRAP_FAILED_RESTORED', 'SERVER104_BOOTSTRAP_FAILED_RESTORED')

 def next_action(self):
    try:
        return self.receive()
    except access88.AccessBusy88:
        return None
    except ValueError as error:
        self.error = error_code(error)
        return None

 def run_rollout_command(self, rollout, action):
    try:
        rollout.handle(action, self.request_label118)
    except Exception as error:
        self.reject(error_code(error))
    else:
        self.request_result = 'COMPLETED'
        self.error = ''

 def advance_rollout(self, rollout):
    try:
        return rollout.tick()
    except Exception as error:
        if rollout.fence or self.busy:
            return rollout.failed(error)
        self.error = error_code(error)
        time.sleep(.25)
        return True

 def run_legacy_update(self):
    if trial171.running(self.root):
        self.reject('TRIAL171_ALREADY_ACTIVE')
        return True
    from .update115 import execute
    try:
        return execute(self, self.update_request115)
    except Exception as error:
        self.hold_live(error_code(error))
        self.reap()
        self.busy = False
        self.request_result = 'FAILED'
        review_required(self.root, self.key, 'UPDATE115_OPERATION_FAILED')
        self.report('RECOVERY_REQUIRED', 'SERVER115_OPERATION_FAILED')
        return False

 def reject(self, reason):
    self.request_result = 'REJECTED'
    self.error = reason
    self.busy = False

 def return_trial_if_needed(self):
    if not trial171.running(self.root):
        return True
    try:
        self.restore_trial()
        return True
    except Exception as error:
        # The signed trial journal is retained so an offline recovery can resume the return.
        self.busy = False
        if self.request_id:
            self.request_result = 'FAILED'
        self.report('RECOVERY_REQUIRED', error_code(error))
        return False

 def change_generation(self, rollout, action):
    trial = trial171.running(self.root)
    restarting = action == 'RESTART'
    next_config = self.c
    if rollout and not trial:
        try:
            rollout.finish_completed()
        except Exception as error:
            self.reject(error_code(error))
            return True
        if restarting and rollout.pending and not rollout.awaiting_players():
            self.reject('FOLDER118_BUSY')
            return True

    self.busy = True
    if restarting:
        self.report('CHECKING', '')
        try:
            next_config = config(self.server, Path(self.c['java']))
            if inventory_digest(self.changes.inventory()) != self.expected:
                raise ValueError('SERVER105_MODS_CHANGED')
            if rollout and rollout.awaiting_players():
                rollout.pause_waiting_offer()
        except Exception as error:
            self.reject(error_code(error))
            self.report('RUNNING')
            return True

    try:
        self.stop_game('RESTART125' if restarting else 'SHUTDOWN')
        if not self.return_trial_if_needed():
            return False
        if not restarting:
            reason = ''
            if rollout and rollout.awaiting_players():
                try:
                    rollout.pause_waiting_offer()
                except (OSError, ValueError, subprocess.SubprocessError) as error:
                    # The next owner can recover the signed journal after a saved stop.
                    reason = error_code(error)
            self.busy = False
            self.request_result = 'COMPLETED'
            self.report('STOPPED', reason)
            return False
        if trial:
            next_config = config(self.server, Path(self.c['java']))
        if inventory(self.server) != self.expected:
            raise ValueError('SERVER105_MODS_CHANGED')
        self.c = next_config
        self.report('RESTARTING', '')
        self.start_game()
    except Exception as error:
        reason = error_code(error)
        self.hold_live(reason)
        self.reap()
        self.busy = False
        self.request_result = 'FAILED'
        self.report('FAILED', reason)
        return False
    self.busy = False
    self.request_result = 'COMPLETED'
    return True

 def hold_live(self,reason):
  while True:
   try:
    if self.all_exited():return
   except Exception:pass # Unknown native liveness is never treated as an empty Job.
   self.busy=False
   try:self.report('WAITING_FOR_STOP',reason)
   except Exception:pass # Full disk must not end the owner and kill an unsaved game.
   try:
    if self.receive()=='SHUTDOWN':self.stop_game()
   except Exception:pass
   time.sleep(.25)
 def close(self):
  rollout=getattr(self,'rollout118',None)
  if rollout:rollout.close()
  # Never close a live/unknown Job from a recoverable timeout or disk-error path.
  try:
   if self.all_exited():self.reap()
  except Exception:pass

def error_code(error):
 code=str(error)
 if re.fullmatch('[A-Z][A-Z0-9_]{1,100}',code):return code
 now=time.monotonic();signature=(type(error).__name__,code)
 previous=globals().get('_last_error_detail104')
 if previous is None or previous[0]!=signature or now-previous[1]>=60:
  globals()['_last_error_detail104']=(signature,now)
  try:
   print('[MaRed controller exception]',file=sys.stderr)
   __import__('traceback').print_exception(type(error),error,error.__traceback__,file=sys.stderr)
  except Exception:pass
 return 'SERVER104_OPERATION_FAILED'
