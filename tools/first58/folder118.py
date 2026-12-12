"""Paired publication/consent bridge for the real server-folder owner.
No world copy, no PID adoption, no unapproved install. All remote actions still pass
Access88/Maop113. The existing signed control journal remains the cohort authority.
"""
from pathlib import Path
import hashlib,json,os,re,subprocess,threading,time,uuid,zipfile,tempfile
from .common import safe,sha,atomic,inventory,inventory_digest,json_write
from .bridge67 import read,write
from . import dedicated74 as base,publication83,publication79
from .install70 import policy
from . import trial171
from .transition81 import validate,Progress81

AUTONOMOUS_STAGES = {'STAGE_AUTO_WAIT', 'STAGE_ONCE_WAIT'}
STAGE_ACTIONS = {'STAGE', 'STAGE_AUTO', 'STAGE_ONCE', 'PREPARE', 'PUBLISH_BASELINE'} | AUTONOMOUS_STAGES
ACTIONS = STAGE_ACTIONS | {'OFFER','COMMIT','CANCEL','CLOSE','STATUS','LOCAL_TEST_ON','LOCAL_TEST_OFF','CONTINUE_WAIT','PUBLISH_ROUTE'}
TERMINAL={'CLOSED','CANCELLED','RESTORED'}
INSTALL_WINDOW=30
COMMIT_RETRY_DELAYS=(0,3,4,6,10)
COMMIT_CONFIRM_WINDOW=10
OFFER_REFUSALS=frozenset({'REMOTE72_NO_PLAYERS','REMOTE72_UNSUPPORTED_PLAYERS','REMOTE72_DEVICE_REQUIRED','REMOTE72_OFFER_BUSY','REMOTE72_OFFER_INVALID','REMOTE72_OFFER_REFUSED'})
COMMIT_SUCCESS='CONTROL73_COMMIT_COMMITTED'
COMMIT_RETRY=frozenset({'CONTROL73_COMMIT_BUSY','CONTROL73_COMMIT_WAITING_PLAYERS','CONTROL73_COMMIT_IO_RETRY'})
COMMIT_REFUSALS=frozenset({'CONTROL73_COMMIT_ARTIFACT_CHANGED','CONTROL73_COMMIT_EXPIRED',
    'CONTROL73_COMMIT_UNAVAILABLE','CONTROL73_COMMIT_STALE_ROUND','CONTROL73_COMMIT_REFUSED'})

def settings118(root,key):
 d=read(root/'settings118',key);o=read(root/'owner104',key)
 if set(d)!={'schema','run','profile','java','minecraft','neoforge','level','port','bind','auth'} or d['schema']!='118' or d['run']!=o.get('run') or d['profile']!=o.get('profile') or safe(Path(d['profile']))/'.genesis/server104'!=root:raise ValueError('FOLDER118_SETTINGS')
 if read(root/'owner118',key)!=dict(schema='118',run=d['run']):raise ValueError('FOLDER118_NEW_OWNER_REQUIRED')
 props=base.properties(Path(d['profile']))
 if any(d[k]!=props[v] for k,v in [('level','level-name'),('port','server-port'),('bind','server-ip'),('auth','online-mode')]):raise ValueError('FOLDER118_SERVER_MODE_CHANGED')
 marker=safe(root/'owner-device-rollout')
 modern=marker.is_file() and read(marker,key)==dict(schema='1',run=d['run'])
 return dict(d,schema=74,initialGeneration=0,deviceRollout=modern)

def initialize(owner):
 root=owner.root;key=owner.key
 from .server_route import restore
 restore(root,key)
 for v in (76,77,78,81,82,83,118):write(root/f'owner{v}',key,dict(schema=str(v),run=owner.run))
 write(root/'owner-device-rollout',key,dict(schema='1',run=owner.run))
 write(root/'settings118',key,dict(schema='118',run=owner.run,profile=str(owner.server),**{k:str(owner.c[k]) for k in ('java','minecraft','neoforge','level','port','bind','auth')}))
 for folder in ('releases','stages118','channels118'):safe(root/folder).mkdir(exist_ok=True)
 # Local configuration outlives a controller run.
 from .https78 import FIELDS
 from .publication85 import CONFIG_FIELDS
 for name,schema,fields,code in (('https78.cfg','78',FIELDS,'FOLDER118_TLS_RECORD'),
                                ('renew85.cfg','85',CONFIG_FIELDS,'RENEWAL85_CONFIG')):
  path=root/name
  if path.is_file():
   d=read(path,key)
   if set(d)!=fields or d['schema']!=schema:raise ValueError(code)
   d.update(run=owner.run,revision=str(uuid.uuid4()));write(path,key,d)
 return FolderRollout118(owner)

class FolderRollout118:
 def __init__(self,owner):
  self.o=owner;self.root=owner.root;self.key=owner.key;self.pending=None;self.fence=None;self.state=None;self.at=0;self.error='';self.serial=0;self.next=0;self.lock=threading.RLock();self.stop=threading.Event();self.thread=None;self.signer=None;self.target=False;self.progress=Progress81();self.closing=False;self.phase118='IDLE';self.cancel_request=None;self.baseline_binding=None
  self.baseline_probe=None;self.baseline_retry_at=0;self.baseline_error=''
  self.resume_queued=True
  self.resume_poll_at=0
  from .renew85 import Manager85
  self.https=Manager85(owner.app,self.root,owner.c['java'])
  # A new owner never replays a committed network round or pretends the old server saved.
  if (self.root/'rollout118').exists():
   d=read(self.root/'rollout118',self.key)
   if d.get('schema')!='118' or d.get('phase') not in TERMINAL:
    from .inplace104 import review_required
    review_required(self.root,self.key,'FOLDER118_INTERRUPTED_ROUND')
  self.rebind_baseline()
  from .folder120 import FolderServices120
  self.services120=FolderServices120(self)
 def rebind_baseline(self):
  p=self.root/'publication75'
  if p.exists():
   d=read(p,self.key)
   if set(d)!={'schema','run','label','release'} or d['schema']!='75':raise ValueError('FOLDER118_BASELINE')
   base.label(d['label']);uuid.UUID(d['release']);write(p,self.key,dict(d,run=self.o.run))
 def tool(self,*args):
  with self.lock:return base.core(self.o.app,self.o.c['java'],*args,timeout=15 if args[0] in {'inspect','pulse','admit','close'} else 180)
 def report_source_progress(self):
  if self.o.all_exited():
   raise ValueError('FOLDER118_SOURCE_EXIT')
  self.o.report()

 def checkpoint(self):
  self.report_source_progress()
  if inventory(self.o.server)!=self.o.expected:
   raise ValueError('FOLDER118_SOURCE_CHANGED')
 def event(self,phase,*,label=None,**values):
  self.serial+=1;self.phase118=phase
  d=dict(schema='118',run=self.o.run,phase=phase,serial=str(self.serial),at=str(int(time.time()*1000)),label=label or (self.pending['label'] if self.pending else 'none'),**{k:str(v) for k,v in values.items()})
  if self.pending:
   p=self.pending;prior=p.get('prior') or {};binding=dict(schema='118',run=self.o.run,label=p['label'],source=str(p['source']),target=str(p['source']+1),oldInventory=p['old'],newInventory=p['new'],release=p['info']['release'],client=p['info']['client'],server=p['info']['server'],priorLabel=prior.get('label','none'),priorRelease=prior.get('release','none'),codeSeal=p['codeSeal'],change=p['change'] or 'none',level=p['level'])
   write(self.root/'rollout118.binding',self.key,binding);d['binding']=sha(self.root/'rollout118.binding',16384)
   d['recovery']='1'
   if p.get('targetLaunch'):d['targetLaunch']=p['targetLaunch']
   if p.get('round'):d.setdefault('round',p['round'])
  write(self.root/'rollout118',self.key,d)
  try:json_write(self.root/'logs/rollout118.json',d)
  except OSError:pass
  history=getattr(self.o,'history104',None)
  if history:
   history.append('RELEASE',phase,self.o.generation,label=d['label'],
                  release=d.get('release') or (self.pending['info']['release'] if self.pending else 'none'),
                  reason=d.get('reason',d.get('commitError','')))
 def command(self,action,round_id='none',label=None):
  o=self.o;o.sequence+=1;d=dict(schema='74',run=o.run,generation=str(o.generation),inventory=o.expected,sequence=str(o.sequence),request=str(uuid.uuid4()),action=action,round=round_id,label=label or (self.pending['label'] if self.pending else 'r1'))
  write(o.channel/f'server-{o.generation}.command',self.key,d);return d
 def offer_refusal(self):
  request=self.pending.get('offerCommand')
  result=self.command_outcome(request,'offer-result',OFFER_REFUSALS|{'REMOTE72_OFFERED'})
  return result if result in OFFER_REFUSALS else ''
 def command_outcome(self,request,filename,allowed,*,round_bound=False):
  if not request:return ''
  path=self.o.channel/f'server-{self.o.generation}.{filename}'
  if not path.is_file():return ''
  result=read(path,self.key)
  fields={'schema','run','generation','inventory','sequence','request','label'}
  if round_bound:fields.add('round')
  invalid='FOLDER118_COMMIT_RECEIPT' if round_bound else 'FOLDER118_OFFER_RECEIPT'
  if set(result)!=fields|{'result'}:raise ValueError(invalid)
  if any(result[field]!=request[field] for field in fields):return ''
  code=result['result']
  if code not in allowed:raise ValueError(invalid)
  return code
 def verify_baseline(self,selected,info):
  pair=self.root/'releases'/selected['label']
  if info['release']!=selected['release']:
   raise ValueError('FOLDER118_BASELINE_BINDING')
  plan=policy(self.o.server/'mods',pair/'server.zip',info)
  before,after=plan['before'],plan['after']
  report=self.root/'logs/baseline118.json'
  running_changed=self.o.expected!=inventory_digest(after)
  if before!=after or running_changed:
   try:
    json_write(report,dict(
        label=selected['label'],release=selected['release'],
        missing=sorted(after.keys()-before.keys()),
        extra=sorted(before.keys()-after.keys()),
        changed=sorted(name for name in before.keys()&after.keys() if before[name]!=after[name]),
        runningChanged=running_changed))
   except OSError:pass
   raise ValueError('FOLDER118_BASELINE_RUNTIME_CHANGED')
  try:report.unlink(missing_ok=True)
  except OSError:pass
  self.baseline_binding=(selected['label'],selected['release'],self.o.expected)

 def check_idle_baseline(self):
  if self.pending:return
  pointer=self.root/'publication75'
  selected=read(pointer,self.key) if pointer.is_file() else None
  binding=(selected['label'],selected['release'],self.o.expected) if selected else None
  now=time.monotonic()
  if self.baseline_probe==binding and now<self.baseline_retry_at:return
  if binding==self.baseline_binding and not self.baseline_error:return
  previous=self.baseline_error
  self.baseline_binding=None
  self.baseline_probe=binding
  self.baseline_retry_at=now+30
  self.baseline_error=''
  if selected:
   from .inplace104 import error_code
   try:
    if selected.get('run')!=self.o.run:raise ValueError('FOLDER118_BASELINE_BINDING')
    info=self.tool('verify-history',self.root/'releases'/base.label(selected['label']),self.root/'publisher73/public.der')
    self.verify_baseline(selected,info)
   except (OSError,ValueError,subprocess.SubprocessError) as error:self.baseline_error=error_code(error)
  if self.o.error in {'',previous}:self.o.error=self.baseline_error
 def stage(self,label,baseline=False,*,once=False,autonomous=False,queued=None):
  o=self.o;base.label(label)
  if o.generation>=999999999:raise ValueError('FOLDER118_GENERATION_LIMIT')
  if self.pending or self.fence or o.changes.load() or (self.root/'review104').exists():raise ValueError('FOLDER118_BUSY')
  self.checkpoint()
  active=self.root/'control73/active73'
  if active.exists():
   s=self.tool('inspect',self.root)
   if s['phase'] not in {'CANCELLED','CLOSED'}:raise ValueError('FOLDER118_ACTIVE_ROUND')
   self.tool('close',self.root)
  pair=self.root/'releases'/label
  pointer=self.root/'publication75'
  # The first baseline identifies the already-running code. It never opens an install round.
  historical=baseline and not pointer.exists()
  info=publication83.verify_pair(o.app,self.root,pair,self.root/'publisher73/public.der',self.report_source_progress,historical=historical)
  if not baseline and int(info['expires'])-int(time.time()*1000)<300000:
   raise ValueError('FOLDER118_OFFER_EXPIRING')
  settings=settings118(self.root,self.key)
  if info['minecraft']!=o.c['minecraft'] or info['neoforge']!=o.c['neoforge'] or not base.published_port_matches(settings,info['game']):raise ValueError('FOLDER118_VERSION_OR_ADDRESS')
  if base.legacy_local_only(settings) and not base.local_routes(info['game'],info['endpoint']):raise ValueError('FOLDER118_OFFLINE_LOOPBACK')
  previous=None
  if (self.root/'publication75').exists():
   prior=read(self.root/'publication75',self.key);previous=self.tool('verify-history',self.root/'releases'/prior['label'],self.root/'publisher73/public.der')
   if previous['release']!=prior['release'] or prior.get('run')!=o.run:
    raise ValueError('FOLDER118_BASELINE_BINDING')
   if not baseline:self.verify_baseline(prior,previous)
   if info['release']!=previous['release']:
    # Reuse the already signature-verifying ancestor walker for cancelled intermediate releases.
    from .dedicated76 import Owner76
    class Chain:
     pass
    c=Chain();c.root=self.root;c.previous_info=previous;c.tool=self.tool
    if not Owner76.successor(c,info):raise ValueError('FOLDER118_RELEASE_CHAIN')
   if any(info[k]!=previous[k] for k in ('game','endpoint','distribution','signer')):raise ValueError('FOLDER118_IDENTITY_CHANGED')
  approved=policy(o.server/'mods',pair/'server.zip',info)
  if once:
   if approved['before']==approved['after'] or not previous:
    raise ValueError('TRIAL171_SERVER_MOD_AND_WORLD_REQUIRED')
   old_level=o.c['level']
   if not safe(o.server/old_level).is_dir():raise ValueError('TRIAL171_SERVER_MOD_AND_WORLD_REQUIRED')
   if any((o.server/(old_level+suffix)).exists() for suffix in ('_nether','_the_end')):
    raise ValueError('TRIAL171_SPLIT_WORLD')
  if baseline:
   if approved['before']!=approved['after']:raise ValueError('PUBLICATION83_SERVER_CODE_DIFFERS')
   if previous and publication83.call(o.app,self.root,'client-seal',pair,self.root/'publisher73/public.der',checkpoint=self.report_source_progress)!=publication83.call(o.app,self.root,'client-seal',self.root/'releases'/prior['label'],self.root/'publisher73/public.der',checkpoint=self.report_source_progress):raise ValueError('PUBLICATION83_CLIENT_CODE_DIFFERS')
   if not previous:
    first=publication83.call(o.app,self.root,'baseline',self.root/'publisher73',self.root/'releases',checkpoint=self.report_source_progress)
    if first['path']!=str(pair):raise ValueError('PUBLICATION83_FIRST_REQUIRED')
   self.checkpoint()
   if hasattr(self,'services120'):self.services120.withdraw()
   write(self.root/'publication75',self.key,dict(schema='75',run=o.run,label=label,release=info['release']));self.baseline_binding=(label,info['release'],o.expected);self.event('CLOSED',release=info['release']);return
  # Initial baseline must be explicitly selected, so the first transition has a trusted source identity.
  if previous is None or info['release']==previous['release']:raise ValueError('FOLDER118_BASELINE_REQUIRED')
  if queued is not None:
   current = dict(label=label, release=info['release'], client=info['client'], server=info['server'],
                  priorLabel=prior['label'], priorRelease=prior['release'], oldInventory=o.expected,
                  level=o.c['level'])
   if any(queued[k]!=v for k,v in current.items()):
    raise ValueError('FOLDER118_QUEUED_RELEASE_CHANGED')
  else:
   from .https78 import load,status
   _,_,tls=load(self.root)
   transport=status(self.root)
   if not tls or tls['enabled']!='true' or tls['endpoint']!=info['endpoint'] or transport['state']!='RUNNING_TLS':
    raise ValueError('FOLDER118_HTTPS_REQUIRED')
  with tempfile.TemporaryDirectory(prefix='extract-',dir=self.root/'stages118') as directory:
   stage=safe(Path(directory));updates={};total=0
   with zipfile.ZipFile(safe(pair/'server.zip')) as z:
    for e in info['files']:
     name=e['path'][5:]
     if approved['before'].get(name)==e['sha256']:continue
     total+=e['bytes']
     if total>256*1024*1024:raise ValueError('FOLDER118_PACKAGE_LIMIT')
     path=safe(stage/name)
     with z.open('files/'+e['path']) as stream:data=stream.read(e['bytes']+1)
     if len(data)!=e['bytes'] or hashlib.sha256(data).hexdigest()!=e['sha256']:raise ValueError('FOLDER118_PACKAGE_CHANGED')
     atomic(path,data,new=True);updates[name]=path
   remove=set(approved['before'])-set(approved['after'])
   self.checkpoint()
   from .inplace104 import lease
   # Stage immutable copies while the running game keeps its lifetime lease.
   with lease(self.root/'prepare118.lock'):
    if o.changes.inventory()!=approved['before']:raise ValueError('FOLDER118_SOURCE_CHANGED')
    change=o.changes.stage(updates,remove,approval=o.changes.approve(o.changes.review(updates,remove)))
  # A client-only update still needs an immutable empty server change plan, not a fabricated trial.
  if change is None:
   self.pending=dict(label=label,info=info,approved=approved,pair=pair,change='',source=o.generation,old=o.expected,new=o.expected,codeSeal=hashlib.sha256(json.dumps(approved['after'],sort_keys=True).encode()).hexdigest(),clientOnly=True)
  else:
   d,plan,_=o.changes.load()
   self.pending=dict(label=label,info=info,approved=approved,pair=pair,change=change,source=o.generation,old=o.expected,new=inventory_digest(approved['after']),codeSeal=d['plan'],clientOnly=False)
  # Server-side prepared() verifies the same artifact/transaction, not UI booleans.
  p=self.pending;p['prior']=prior if previous else None;p['level']=o.c['level']
  p['stageRequest']=queued['stageRequest'] if queued is not None else o.request_id
  p['once']=once
  if autonomous:
   p['autonomous']=True
  if p['clientOnly']:write(self.root/'clientonly118',self.key,dict(schema='118',run=o.run,generation=str(o.generation),inventory=p['old'],codeSeal=p['codeSeal'],release=info['release'],client=info['client'],server=info['server']))
  write(self.root/'prepared74',self.key,dict(schema='74',run=o.run,generation=str(o.generation),oldInventory=p['old'],newInventory=p['new'],release=info['release'],client=info['client'],server=info['server'],label=label,codeSeal=p['codeSeal']))
  # Persist the authenticated source/target binding before exposing the next release.
  fields = dict(release=info['release'], change=change or 'none')
  self.state=None;self.at=0;self.error=''
  dest=safe(o.server/'config/mared/remote-updates'/label);dest.mkdir(parents=True,exist_ok=True)
  for file in (pair/'public').iterdir():
   target=safe(dest/file.name);data=file.read_bytes()
   if target.exists() and target.read_bytes()!=data:raise ValueError('FOLDER118_PUBLIC_CHANGED')
   if not target.exists():atomic(target,data,new=True)
  if hasattr(self,'services120'):self.services120.withdraw()
  if queued is not None or autonomous and self.players_present() is False:
   self.wait_for_players()
   return
  if autonomous:
   p['offerState']='OFFERING'
   fields.update(offerState='OFFERING',stageRequest=p['stageRequest'])
  self.event('PREPARED',**fields)
  self.publish_offer(tls)
  p['offerCommand']=self.command('PREPARE_OFFER118');self.offer_deadline=time.monotonic()+90
 def publish_offer(self, tls):
  from .https78 import java_check
  pending = self.pending
  info = pending['info']
  write(self.root/'publication75', self.key,
        dict(schema='75', run=self.o.run, label=pending['label'], release=info['release']))
  # Verify the owned listener before starting any participant's response timer.
  probe = java_check(self.o.app, self.o.c['java'], 'probe-owner', info['endpoint'],
                     self.root/'publisher73/public.der', tls['bind'], tls['fingerprint'])
  if (probe['release'], probe['signer'], probe['archive']) != (info['release'], info['signer'], info['client']):
   raise ValueError('HTTPS78_WRONG_RELEASE')
 def wait_for_players(self):
  pending = self.pending
  write(self.root/'publication75', self.key, pending['prior'])
  self.event('PREPARED', release=pending['info']['release'],
             offerState='WAITING_PLAYERS', stageRequest=pending['stageRequest'],
             applyMode='ONCE' if pending['once'] else 'PERSISTENT')
  pending.update(offerState='WAITING_PLAYERS',offerCommand=None)
 def awaiting_players(self):
  return bool(self.pending and not self.fence and
              self.pending.get('offerState')=='WAITING_PLAYERS')
 def players_present(self):
  owner = self.o
  record = owner.channel/f'server-{owner.generation}.presence'
  if not record.is_file():
   return None
  presence = read(record, self.key)
  binding = dict(schema='74', run=owner.run, generation=str(owner.generation), inventory=owner.expected)
  if (presence.keys() != binding.keys() | {'players'} or any(presence[k] != v for k,v in binding.items())
      or not re.fullmatch(r'0|[1-9][0-9]{0,9}', presence['players'])):
   raise ValueError('FOLDER118_PRESENCE_BINDING')
  return int(presence['players']) > 0
 def resume_waiting_offer(self, now):
  pending = self.pending
  if int(pending['info']['expires']) - int(time.time()*1000) < 300000:
   self.cancel_stage('FOLDER118_OFFER_EXPIRING')
   return
  if not self.players_present():
   return
  # Between attempts leave the previous release available to joining players.
  from .https78 import load, status
  self.next = now + 5
  _,_,tls = load(self.root)
  if not tls or tls['endpoint'] != pending['info']['endpoint'] or status(self.root)['state'] != 'RUNNING_TLS':
   return
  self.verify_pending()
  pointer = self.root/'publication75'
  if read(pointer, self.key) != pending['prior']:
   raise ValueError('FOLDER118_BASELINE_BINDING')
  try:
   self.publish_offer(tls)
   # Consume the saved offer before a native command can reach any participant.
   self.event('PREPARED', release=pending['info']['release'],
              offerState='OFFERING', stageRequest=pending['stageRequest'])
  except (OSError, ValueError, subprocess.SubprocessError):
   write(pointer, self.key, pending['prior'])
   raise
  pending.update(offerState='OFFERING', offerCommand=None)
  self.offer_deadline = time.monotonic() + 90
  pending['offerCommand'] = self.command('PREPARE_OFFER118')
 def fence_call(self,action):
  p=self.pending
  return publication83.command(self.o.app,self.root,'com.fixmer.genesis.technology.server.remote.CommitFence81',action,self.root,self.fence['round'] if self.fence else self.state['round'],p['label'],p['source'],p['source']+1)
 def verify_pending(self):
  p=self.pending
  if not p:raise ValueError('FOLDER118_NOT_PREPARED')
  settings118(self.root,self.key)
  self.checkpoint()
  proof=read(self.root/'prepared74',self.key)
  if proof['codeSeal']!=p['codeSeal'] or proof['oldInventory']!=self.o.expected:raise ValueError('FOLDER118_ARTIFACT_CHANGED')
  if not p['clientOnly']:
   d,plan,_=self.o.changes.load()
   if d['id']!=p['change'] or d['phase']!='PREPARED' or d['plan']!=p['codeSeal'] or plan['before']!=p['approved']['before'] or plan['after']!=p['approved']['after']:raise ValueError('FOLDER118_ARTIFACT_CHANGED')
   for name,change in plan['changes'].items():
    for field,folder in [('old','before'),('new','after')]:
     if change[field] and sha(self.root/'changes'/d['id']/folder/name,64*1024*1024)!=change[field]:raise ValueError('FOLDER118_ARTIFACT_CHANGED')
  info=self.tool('verify',p['pair'],self.root/'publisher73/public.der')
  if info!=p['info']:raise ValueError('FOLDER118_PAIR_CHANGED')
 def stage_safely(self,label,*,baseline=False,once=False,autonomous=False,queued=None):
  if trial171.running(self.root):raise ValueError('TRIAL171_ALREADY_ACTIVE')
  if self.pending or self.fence or self.o.changes.load() or (self.root/'review104').exists():
   raise ValueError('FOLDER118_BUSY')
  pointer=self.root/'publication75'
  before=read(pointer,self.key) if pointer.exists() else None
  journal=self.root/'rollout118'
  saved=read(journal,self.key) if queued is not None else None
  try:
   self.stage(label,baseline,once=once,autonomous=autonomous,queued=queued)
  except Exception:
   if not (self.root/'control73/active73').exists():
    changes=self.o.changes
    loaded=changes.load()
    if loaded and loaded[0]['phase']=='PREPARED' and changes.inventory()==loaded[1]['before']:
     changes.restore()
     changes.finish(False)
    if before:write(pointer,self.key,before)
    else:pointer.unlink(missing_ok=True)
    self.pending=None
    for name in ('prepared74','clientonly118'):
     (self.root/name).unlink(missing_ok=True)
    if saved is None:self.event('CANCELLED',reason='PREPARATION_FAILED')
    else:write(journal,self.key,saved)
   raise
 def resume_saved_offer(self,now):
  if self.pending or not self.resume_queued or self.o.phase!='RUNNING' or now<self.resume_poll_at:
   return
  self.resume_poll_at=now+5
  path=self.root/'rollout118'
  record=read(path,self.key) if path.is_file() else {}
  if record.get('phase')!='RESTORED' or not record.get('queuedOffer'):
   self.resume_queued=False
   return
  try:
   queued=json.loads(record['queuedOffer'])
   if (not isinstance(queued,dict) or queued.keys()!=QUEUED_FIELDS
       or queued['label']!=record['label'] or queued['applyMode'] not in {'PERSISTENT','ONCE'}
       or not valid_stage_request(queued['stageRequest'])):
    raise ValueError('FOLDER118_QUEUED_RELEASE_CHANGED')
   self.stage_safely(queued['label'],once=queued['applyMode']=='ONCE',autonomous=True,queued=queued)
   self.pending['autoCommit']=True
  except ValueError as failed:
   from .inplace104 import error_code
   reason=error_code(failed)
   if reason in {'FOLDER118_BUSY','SERVER104_CHANGE_PENDING'}:
    return
   self.event('CANCELLED',label=record['label'],reason=reason)
   self.o.error=reason
  self.resume_queued=False
 def pause_waiting_offer(self):
  if not self.awaiting_players() or (self.root/'control73/active73').exists():
   raise ValueError('FOLDER118_ACTIVE_ROUND')
  record=read(self.root/'rollout118',self.key)
  binding=self.root/'rollout118.binding'
  if sha(binding,16384)!=record.get('binding'):
   raise ValueError('FOLDER118_RECOVERY_BINDING')
  queued=waiting_intent(record,read(binding,self.key))
  if queued is None:
   raise ValueError('FOLDER118_QUEUED_RELEASE_CHANGED')
  self.cancel_stage(queued=queued)
  self.resume_queued=True
  self.resume_poll_at=0
 def handle(self,action,label):
  o=self.o
  if action=='PUBLISH_ROUTE':
   if trial171.running(self.root):raise ValueError('TRIAL171_ALREADY_ACTIVE')
   from .server_route import commit
   commit(self,label)
   return
  if action in STAGE_ACTIONS:
   once = action in {'STAGE_ONCE', 'STAGE_ONCE_WAIT'}
   self.stage_safely(label,baseline=action=='PUBLISH_BASELINE',once=once,autonomous=action in AUTONOMOUS_STAGES)
   if self.pending:
    self.pending['autoCommit']=action in {'STAGE_AUTO','STAGE_ONCE'} | AUTONOMOUS_STAGES
   return
  if not self.pending:raise ValueError('FOLDER118_NOT_PREPARED')
  if label!=self.pending['label']:raise ValueError('FOLDER118_LABEL_CHANGED')
  if action=='OFFER':
   if self.fence:raise ValueError('FOLDER118_ALREADY_COMMITTED')
   if self.pending.get('offerState')=='WAITING_PLAYERS':
    self.resume_waiting_offer(time.monotonic())
    return
   self.verify_pending();self.command(action);return
  if action=='COMMIT':
   if self.fence:raise ValueError('FOLDER118_ALREADY_COMMITTED')
   if self.cancel_request or not (self.root/'control73/active73').is_file():
    raise ValueError('FOLDER118_NOT_PREPARED')
   self.inspect_pending()
   if self.state['phase']=='COMMITTED':raise ValueError('FOLDER118_ALREADY_COMMITTED')
   if self.state['phase']!='PREPARING':raise ValueError('FOLDER118_NOT_PREPARED')
   self.verify_pending()
   self.begin_commit(self.state['round'],1)
   self.pending['resumeRequest']=o.request_id
   if self.pending.pop('autoCommitError',''):
    self.event('PREPARED')
   return
  if action=='CANCEL':
   if self.fence:raise ValueError('FOLDER118_COMMIT_IRREVERSIBLE')
   if self.pending.get('offerState')=='WAITING_PLAYERS':
    self.cancel_stage()
    return
   self.cancel_request=self.command('CANCEL');return
  if action=='CLOSE':
   if not self.target_ready() or not (self.closing or self.fresh() and self.state['admission']):raise ValueError('FOLDER118_TARGET_NOT_READY')
   self.finish();return
  if action=='CONTINUE_WAIT':self.progress.acknowledge(o.request_id);return
  if action=='STATUS':return
  if action.startswith('LOCAL_TEST_'):
   if self.fence:raise ValueError('FOLDER118_ALREADY_COMMITTED')
   self.command(action);return
  raise ValueError('FOLDER118_ACTION')
 def fresh(self):return bool(self.state and time.monotonic()-self.at<=5 and not self.error)
 def target_status_ready(self):
  owner, pending = self.o, self.pending
  if not self.target or not pending or owner.generation != pending['source'] + 1 or owner.all_exited():
   return False
  receipt = owner.receipt()
  return bool(receipt and receipt['phase'] in {'READY', 'COMMAND_ACCEPTED'}
              and owner.expected == pending['new'])

 def target_ready(self):
  pending = self.pending
  return bool(pending and self.target_status_ready() and inventory(self.o.server) == pending['new'])
 def start_pump(self):
  self.stop.clear()
  def loop():
   while not self.stop.is_set():
    try:
     # READY is retained native/receipt evidence; a control POST or listening port is insufficient.
     ready=self.target_status_ready()
     current=self.state
     admit=bool(ready and current and self.fresh() and not current['admission']
                and current['installed']>=current['needed'])
     if admit and not self.target_ready():
      raise ValueError('FOLDER118_TARGET_CHANGED')
     s=self.tool('admit' if admit else 'pulse',self.root)
     with self.lock:validate(s,self.fence,self.state,ready);self.state=s;self.at=time.monotonic();self.error=''
    except Exception:self.error='FOLDER118_CONTROL_UNAVAILABLE'
    self.stop.wait(1)
  self.thread=threading.Thread(target=loop,name='genesis-folder118-control',daemon=True);self.thread.start()
 def activate(self):
  started=time.monotonic()
  def timing(stage):
   nonlocal started
   now=time.monotonic()
   try:print(f"MaRed update timing: server-{stage} {now-started:.3f}s",flush=True)
   except OSError:pass
   started=now
  o=self.o;p=self.pending;self.verify_pending();timing('verify-publication');p['round']=self.state['round'];self.event('COMMIT_SEEN');o.busy=True
  cmd=self.command('QUIESCE',self.state['round']);until=time.monotonic()+30
  while time.monotonic()<until:
   d=o.receipt()
   if o.all_exited():raise ValueError('FOLDER118_SOURCE_EXIT')
   if d and d['phase']=='QUIESCED' and all(d[k]==cmd[k] for k in ('sequence','request','round')):break
   o.report();time.sleep(.1)
  else:raise ValueError('FOLDER118_QUIESCE_UNCONFIRMED')
  self.fence=self.fence_call('capture');self.event('COMMITTED',round=self.fence['round'],change=p['change'] or 'none');self.state=None;self.at=0;self.start_pump();o.report('WAITING_ALL_INSTALLED','')
  timing('quiesce-and-fence')
  deadline=time.monotonic()+INSTALL_WINDOW
  while True:
   if o.all_exited():raise ValueError('FOLDER118_SOURCE_EXIT')
   action=self.receive_install_action()
   if action=='SHUTDOWN':
    o.stop_game();o.reap();self.event('INTERRUPTED',reason='OPERATOR_SHUTDOWN')
    o.busy=False;o.request_result='COMPLETED';o.report('STOPPED','');return False
   if action=='CONTINUE_WAIT':
    self.progress.acknowledge(o.request_id);o.request_result='COMPLETED';o.error=''
   elif action:
    o.request_result='REJECTED';o.error='FOLDER118_BUSY'
   # COMMIT already requires the cohort's verified preparation. Wait for a
   # fresh handoff, then start while clients restart. Admission is checked later.
   if self.fresh():break
   if time.monotonic()>=deadline:
    timing('wait-control-timeout');return self.restore_before_apply()
   o.report();time.sleep(.25)
  timing('commit-control-ready')
  if self.fence_call('check')!=self.fence:raise ValueError('FOLDER118_FENCE_CHANGED')
  o.stop_game('SAVE_STOP',self.fence['round']);o.reap();self.event('STOPPED_SAVED',round=self.fence['round']);o.report('RESTARTING','')
  timing('save-and-stop')
  self.event('APPLYING_TARGET')
  from .inplace104 import lease
  with lease(self.root/'game104.lock'),o.world_idle():
   if inventory(o.server)!=p['old']:raise ValueError('FOLDER118_SOURCE_CHANGED')
   if p.get('once'):trial171.begin(o,p)
   if not p['clientOnly']:o.changes.apply()
   if inventory(o.server)!=p['new']:raise ValueError('FOLDER118_TARGET_CHANGED')
  timing('apply-server-mods')
  def bind_launch(launch):
   p['targetLaunch']=launch
   self.event('STARTING_TARGET')
  o.start_game(before_spawn=bind_launch)
  timing('start-target')
  self.event('ACTIVE_UPDATED')
  self.target=True;o.busy=False;o.report('RUNNING','');return True
 def receive_install_action(self):
  from .access88 import AccessBusy88
  from .inplace104 import error_code
  try:return self.o.receive()
  except AccessBusy88:return None
  except ValueError as error:self.o.error=error_code(error);return None
 def restore_before_apply(self):
  """End a timed-out committed round before changing server mods or loading a new world."""
  o=self.o;p=self.pending;fence=self.fence
  self.stop.set()
  if self.thread:
   self.thread.join(20)
   if self.thread.is_alive():raise ValueError('FOLDER118_PUMP_BUSY')
  self.verify_pending()
  if self.fence_call('check')!=fence or inventory(o.server)!=p['old']:
   raise ValueError('FOLDER118_FENCE_CHANGED')
  # Stop and save the OLD generation before closing the round or retiring its PREPARED journal.
  o.stop_game('SAVE_STOP',fence['round']);o.reap()
  self.event('RETURNING_PRIOR',reason='FOLDER118_CLIENT_INSTALL_TIMEOUT')
  self.tool('close',self.root)
  from .inplace104 import lease
  with lease(self.root/'game104.lock'),o.world_idle():
   if inventory(o.server)!=p['old']:raise ValueError('FOLDER118_SOURCE_CHANGED')
   if not p['clientOnly']:
    o.changes.restore();o.changes.finish(False)
  write(self.root/'publication75',self.key,p['prior'])
  o.report('RESTARTING','FOLDER118_CLIENT_INSTALL_TIMEOUT')
  o.start_game()
  self.event('RESTORED',reason='FOLDER118_CLIENT_INSTALL_TIMEOUT')
  self.services120.restored(p,fence)
  self.pending=self.fence=self.state=None
  self.error='';o.busy=False
  for name in ('prepared74','clientonly118','admission82.local'):
   (self.root/name).unlink(missing_ok=True)
  o.report('RUNNING','FOLDER118_CLIENT_INSTALL_TIMEOUT')
  return True
 def tick(self):
  o=self.o
  now=time.monotonic()
  self.check_idle_baseline()
  if not trial171.running(self.root):
   self.resume_saved_offer(now)
   if self.pending or not self.resume_queued:self.services120.tick()
  self.https.tick()
  if (self.root/'publisher73/private.der').is_file() and self.signer is None:
   self.signer=subprocess.Popen([o.c['java'],'-cp',str(__import__('first58.runtime',fromlist=['core_classpath']).core_classpath(o.app)),'com.fixmer.genesis.technology.server.remote.BootstrapPublisher76','serve',str(self.root)],stdin=subprocess.PIPE,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,env=base.environment(o.c['java'],o.server),creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0),close_fds=True)
  if self.signer and self.signer.poll() is not None:
   self.signer.stdin.close();self.signer=None;self.error='FOLDER118_SIGNER_EXIT'
  now=time.monotonic()
  if not self.pending or now<self.next:return True
  self.next=now+1
  if self.fence:
   try:self.finish_completed()
   except (OSError,ValueError,subprocess.SubprocessError) as failed:
    # A transient close failure must not stop the running target.
    from .inplace104 import error_code
    self.error=error_code(failed)
    self.next=time.monotonic()+5
   return True
  if self.state and self.state['phase']=='CANCELLED':
   self.cancel_stage()
   return True
  if not (self.root/'control73/active73').exists():
   if self.cancel_request:
    d=o.receipt()
    if d and d['phase']=='COMMAND_ACCEPTED' and all(d[k]==self.cancel_request[k] for k in ('sequence','request','round')):self.cancel_stage()
   elif self.pending.get('offerState')=='WAITING_PLAYERS':
    self.resume_waiting_offer(now)
   else:
    reason=self.offer_refusal()
    if reason=='REMOTE72_NO_PLAYERS' and self.pending.get('autonomous'):
     self.wait_for_players()
     self.error=o.error=''
    elif reason:
     self.cancel_stage(reason)
     self.error=o.error=reason
    elif time.monotonic()>=self.offer_deadline:
     self.cancel_request=self.command('CANCEL')
   return True
  self.inspect_pending()
  if self.state['phase']=='CANCELLED':self.cancel_stage();return True
  if self.state['phase']=='COMMITTED':return self.activate()
  if not self.cancel_request and self.state['phase']=='PREPARING':
   accepted=self.state['accepted']-self.state['aborted']
   automatic=self.pending.get('autoCommit')
   if automatic and self.state['pending']==0 and accepted==0:
    self.cancel_request=self.command('CANCEL')
   elif self.pending.get('autoCommitState') or automatic and self.state['pending']==0 and accepted>0 and self.state['prepared']==accepted:
    self.confirm_automatic_commit(now)
  return True
 def inspect_pending(self):
  state=self.tool('inspect',self.root)
  info=self.pending['info']
  if state['release']!=info['release'] or state['client']!=info['client']:
   raise ValueError('FOLDER118_ROUND_CHANGED')
  self.state=state;self.at=time.monotonic()
 def begin_commit(self,round_id,attempts):
  command=self.command('COMMIT',round_id)
  self.pending['autoCommitState']=dict(round=round_id,attempts=attempts,last=time.monotonic(),command=command)
 def block_commit(self,code):
  if self.pending.get('autoCommitError')!=code:
   self.event('PREPARED',commitError=code,commitRequest=self.pending.get('resumeRequest',''))
   self.pending['autoCommitError']=code
  self.o.error=code
 def confirm_automatic_commit(self,now):
  # Even a successful command receipt cannot replace the signed COMMITTED round.
  p=self.pending;round_id=self.state['round']
  commit=p.setdefault('autoCommitState',dict(round=round_id,attempts=0,last=now))
  if commit['round']!=round_id:raise ValueError('FOLDER118_ROUND_CHANGED')
  if p.get('autoCommitError'):return
  attempt=commit['attempts']
  outcome=self.command_outcome(commit.get('command'),'commit-result',
                               COMMIT_REFUSALS|COMMIT_RETRY|{COMMIT_SUCCESS},round_bound=True)
  if outcome in COMMIT_REFUSALS:
   self.block_commit(outcome)
   return
  late_retry = attempt - len(COMMIT_RETRY_DELAYS)
  if outcome==COMMIT_SUCCESS or late_retry>=0 and not (p.get('autonomous') and outcome in COMMIT_RETRY and late_retry<5):
   if now-commit['last']>=COMMIT_CONFIRM_WINDOW:
    self.block_commit(outcome if outcome in COMMIT_RETRY else 'FOLDER118_COMMIT_UNCONFIRMED')
   return
  delay = COMMIT_RETRY_DELAYS[attempt] if late_retry<0 else min(30, 8 * (2**late_retry))
  if now-commit['last']<delay:return
  if 'pending' in self.state and (self.state['pending'] or self.state['prepared']!=self.state['accepted']-self.state['aborted']):return
  try:self.verify_pending()
  except (OSError,ValueError,subprocess.SubprocessError) as error:
   from .inplace104 import error_code
   self.block_commit(error_code(error))
   return
  self.begin_commit(round_id,attempt+1)
 def cancel_stage(self,reason='',*,queued=None):
  if not self.pending or self.fence:raise ValueError('FOLDER118_COMMIT_IRREVERSIBLE')
  active=(self.root/'control73/active73').exists()
  if active and self.tool('inspect',self.root)['phase']!='CANCELLED':
   raise ValueError('FOLDER118_COMMIT_IRREVERSIBLE')
  if self.pending['change']:
   loaded=self.o.changes.load()
   if self.o.changes.inventory()!=self.pending['approved']['before']:
    raise ValueError('FOLDER118_CANCEL_CHANGED')
   if loaded:
    record,plan,_=loaded
    if record['id']!=self.pending['change'] or plan['before']!=self.pending['approved']['before'] or record['phase'] not in {'PREPARED','RESTORING','RESTORED'}:
     raise ValueError('FOLDER118_CANCEL_CHANGED')
    if record['phase']!='RESTORED':self.o.changes.restore()
    self.o.changes.finish(False)
  if active:self.tool('close',self.root)
  write(self.root/'publication75',self.key,self.pending['prior'])
  if queued is None:
   self.event('CANCELLED',reason=reason,stageRequest=self.pending.get('stageRequest',''),release=self.pending['info']['release'])
  else:
   self.event('RESTORED',reason='WAITING_PLAYERS',queuedOffer=json.dumps(queued,separators=(',',':')))
  self.pending=None;self.state=None;self.cancel_request=None
  for name in ('prepared74','clientonly118'):(self.root/name).unlink(missing_ok=True)
 def view(self,target_ready=None):
  if target_ready is None:target_ready=self.target_status_ready()
  state=dict(self.state or {});state['autoStage157']=True;state['trial171']=True;state['autoOfferWait']=True
  if self.pending:
   state['progress81']=self.progress.view(self.o.phase,state,self.fresh(),self.error,target_ready)
   state['folder118']=True;state['stage118']=self.phase118
   if self.pending.get('autoCommitError'):state['commitError']=self.pending['autoCommitError']
  return state
 def heartbeat(self,target_ready=None):
  if target_ready is None:target_ready=self.target_status_ready()
  o=self.o;self.serial+=1;now=str(int(time.time()*1000));p=self.pending
  json_write(self.root/'logs/folder118-status.json',dict(schema=118,run=o.run,phase=self.phase118,controlFresh=self.fresh(),error=self.error,targetReady=target_ready,installed=self.state.get('installed',0) if self.state else 0,total=self.state.get('total',0) if self.state else 0))
  # Native bootstrap uses the same live runtime, including on a machine with no client.
  selected=read(self.root/'publication75',self.key) if (self.root/'publication75').exists() else None
  admitted=bool(p and self.fence and target_ready and self.fresh()
                and self.state.get('admission') and self.target_ready())
  if selected and o.generation>0:
   receipt=o.receipt() if not o.all_exited() else None
   baseline_available = not p or p.get('offerState')=='WAITING_PLAYERS'
   ready=bool(receipt and receipt['phase'] in {'READY','COMMAND_ACCEPTED'}) and o.phase=='RUNNING' and ((baseline_available and self.baseline_binding==(selected['label'],selected['release'],o.expected)) or admitted)
   ready=ready and not (hasattr(self,'services120') and self.services120.uncertain)
   write(self.root/'bootstrap76.local',self.key,dict(schema='76',run=o.run,at=now,serial=str(self.serial),phase='READY' if ready else 'TRANSITION' if p else 'UNAVAILABLE',label=selected['label'],generation=str(o.generation),release=selected['release']))
  admission=self.root/'admission82.local'
  if admitted:
   write(admission,self.key,dict(schema='82',run=o.run,round=self.fence['round'],source=str(p['source']),target=str(p['source']+1),label=p['label'],release=p['info']['release'],archive=p['info']['client'],serverInventory=p['new'],serial=str(self.serial),controlSequence=str(self.state['serial']),at=now))
  else:admission.unlink(missing_ok=True)
  if hasattr(self,'services120'):self.services120.heartbeat()
 def finish_completed(self):
  state=self.state
  complete=self.fresh() and state and state['admission'] and state['joined']==int(self.fence['total']) if self.fence else False
  if self.target and self.fence and (self.closing or complete) and self.target_ready():
   self.finish()
 def finish(self):
  self.closing=True
  self.stop.set()
  if self.thread:self.thread.join(20)
  if self.thread and self.thread.is_alive():raise ValueError('FOLDER118_PUMP_BUSY')
  result=self.fence_call('close')
  if result!=dict(round=self.fence['round'],phase='CLOSED'):raise ValueError('FOLDER118_CLOSE_UNCONFIRMED')
  completed = self.pending
  self.baseline_binding=(completed['label'],completed['info']['release'],completed['new']);self.event('CLOSED');self.pending=self.fence=self.state=None;self.target=self.closing=False;(self.root/'prepared74').unlink(missing_ok=True);(self.root/'clientonly118').unlink(missing_ok=True);(self.root/'admission82.local').unlink(missing_ok=True)
  if completed['change'] and not completed.get('once'):
   self.o.changes.discard_payloads(completed['change'], completed['codeSeal'], 'COMMITTED')
 def failed(self,error):
  o=self.o
  from .inplace104 import error_code,lease
  reason=error_code(error);self.target=False;self.stop.set()
  if self.thread:self.thread.join(20)
  if self.thread and self.thread.is_alive():reason='FOLDER118_PUMP_BUSY'
  self.event('FAILED',reason=reason)
  (self.root/'admission82.local').unlink(missing_ok=True)
  # Withdraw transfer authority. COMMIT is not converted into a fabricated CANCEL.
  if self.fence:
   try:self.tool('close',self.root)
   except Exception:pass # Signed state freshness expires even when transport/disk is unavailable.
  o.hold_live(reason);o.reap()
  if trial171.running(self.root):
   o.restore_trial()
   o.start_game();o.busy=False;o.report('RUNNING','FOLDER118_RESTORED');return True
  pending=o.changes.load();world=bool(o.channel and any((o.channel/name).exists() for name in ('world104','ready104')))
  # Retain the original local update's early-failure restore policy, without guessing about world compatibility.
  if pending and not world:
   try:
    self.event('RETURNING_PRIOR',reason=reason)
    with lease(self.root/'game104.lock'),o.world_idle():
     if pending[0]['phase']!='RESTORED':o.changes.restore()
     o.changes.finish(False)
    if self.pending and self.pending.get('prior'):write(self.root/'publication75',self.key,self.pending['prior'])
    o.report('RESTARTING','FOLDER118_RESTORING');o.start_game()
    self.event('RESTORED',reason=reason);o.busy=False;o.report('RUNNING','FOLDER118_RESTORED')
    self.services120.restored(self.pending,self.fence)
    self.pending=self.fence=self.state=None;o.report();return True
   except Exception as failed:reason=error_code(failed);o.hold_live(reason);o.reap()
  write(self.root/'review104',self.key,dict(schema='104',reason='FOLDER118_TRANSITION_REVIEW'))
  o.busy=False;o.report('RECOVERY_REQUIRED',reason);return False
 def close(self):
  self.stop.set()
  if self.thread:self.thread.join(20)
  if self.signer:
   self.signer.stdin.close()
   try:self.signer.wait(5)
   except subprocess.TimeoutExpired:self.signer.kill();self.signer.wait(5)
  if hasattr(self,'services120'):self.services120.withdraw()
  self.https.close();(self.root/'bootstrap76.local').unlink(missing_ok=True);(self.root/'admission82.local').unlink(missing_ok=True)


ROLLOUT_REVIEWS=frozenset({
    'FOLDER118_INTERRUPTED_ROUND', 'FOLDER118_TRANSITION_REVIEW', 'INTERRUPTED_CHANGE',
    'FOLDER118_RECOVERY_WORLD_OPEN', 'FOLDER118_RECOVERY_EVIDENCE_MISSING',
    'FOLDER118_RECOVERY_INVENTORY_CHANGED', 'FOLDER118_RECOVERY_BINDING',
    'FOLDER118_RECOVERY_RECORD', 'FOLDER118_RECOVERY_PAIR_CHANGED',
    'FOLDER118_RECOVERY_ROUND_CHANGED',
})
QUEUED_BINDING_FIELDS = ('label','release','client','server','priorLabel','priorRelease','oldInventory','level')
QUEUED_FIELDS = set(QUEUED_BINDING_FIELDS) | {'stageRequest','applyMode'}


def valid_stage_request(nonce):
    try:
        request=uuid.UUID(nonce)
        return request.int!=0 and str(request)==nonce
    except (TypeError,ValueError,AttributeError):
        return False


def waiting_intent(journal,binding):
    if (journal.get('phase')!='PREPARED' or journal.get('offerState')!='WAITING_PLAYERS'
            or journal.get('applyMode') not in {'PERSISTENT','ONCE'} or journal.get('round')
            or not valid_stage_request(journal.get('stageRequest',''))
            or any(journal.get(field)!=binding.get(field) for field in ('run','label','release'))
            or any(field not in binding for field in QUEUED_BINDING_FIELDS)):
        return None
    return dict({field:binding[field] for field in QUEUED_BINDING_FIELDS},
                stageRequest=journal['stageRequest'],applyMode=journal['applyMode'])


def recovery_pending(root,key):
    path=root/'rollout118'
    if not path.exists():
        return False
    try:record=read(path,key)
    except (OSError,ValueError):return True # The planner will report the damaged signed journal.
    return record.get('schema')!='118' or record.get('phase') not in TERMINAL


def rollout_review(root,key,reason):
    path=root/'review104'
    if path.exists():
        existing=read(path,key)
        if existing.get('schema')!='104' or existing.get('reason') not in ROLLOUT_REVIEWS:
            return
    write(path,key,dict(schema='104',reason=reason))


def recover118(app,server,java,*,reviewed=False,locked_level=None):
    """Resolve a stopped folder under its owner, game, preparation and world locks."""
    from contextlib import nullcontext
    from .changes104 import Changes104
    from .inplace104 import identity
    root,key=identity(server)
    if not recovery_pending(root,key):
        return None
    review=root/'review104'
    if review.exists():
        record=read(review,key)
        if record.get('schema')!='104' or record.get('reason') not in ROLLOUT_REVIEWS:
            raise ValueError('RECOVERY_OTHER_REVIEW_REQUIRED')
    result=base.core(app,java,'recovery-plan',server,'REVIEWED' if reviewed else 'AUTO')
    action=result['action']
    if action=='REVIEW':
        rollout_review(root,key,result['reason'])
        raise ValueError(result['reason'])
    if action not in {'RESTORE_PRIOR','KEEP_TARGET'}:
        raise ValueError('FOLDER118_RECOVERY_RECORD')
    binding=result['binding']
    level=binding.get('level')
    lock=base.stopped_world(server,level) if level and level!=locked_level else nullcontext()
    with lock:
        return resolve_rollout(root,key,server,app,java,Changes104(server,root,key),result)


def resolve_rollout(root,key,server,app,java,changes,result):
    path=root/'rollout118'
    journal=read(path,key)
    binding=result['binding']
    if (journal.get('binding')!=sha(root/'rollout118.binding',16384)
            or read(root/'rollout118.binding',key)!=binding
            or journal.get('run')!=binding['run'] or journal.get('label')!=binding['label']):
        raise ValueError('FOLDER118_RECOVERY_BINDING')
    prior=result['action']=='RESTORE_PRIOR'
    label,release=(binding['priorLabel'],binding['priorRelease']) if prior else (binding['label'],binding['release'])
    expected=binding['oldInventory' if prior else 'newInventory']
    pair=root/'releases'/base.label(label)
    info=base.core(app,java,'verify-history',pair,root/'publisher73/public.der')
    if info['release']!=release or (not prior and any(info[k]!=binding[k] for k in ('client','server'))):
        raise ValueError('FOLDER118_RECOVERY_PAIR_CHANGED')

    loaded=changes.load()
    if loaded:
        record,plan,_=loaded
        if (record['id']!=binding['change'] or record['plan']!=binding['codeSeal']
                or inventory_digest(plan['before'])!=binding['oldInventory']
                or inventory_digest(plan['after'])!=binding['newInventory']):
            raise ValueError('FOLDER118_RECOVERY_BINDING')
        goal=plan['before' if prior else 'after']
    else:
        goal=changes.inventory()
    if (inventory_digest(goal)!=expected or any(goal.get(entry['path'][5:])!=entry['sha256']
                                               for entry in info['files'])):
        raise ValueError('FOLDER118_RECOVERY_PAIR_CHANGED')

    active=(root/'control73/active73').exists()
    if active:
        state=base.core(app,java,'inspect',root,timeout=15)
        if (state['release']!=binding['release'] or state['client']!=binding['client']
                or result['round'] not in {'none',state['round']}):
            raise ValueError('FOLDER118_RECOVERY_ROUND_CHANGED')

    if loaded:
        phase=record['phase']
        if prior:
            if phase=='COMMITTED':
                raise ValueError('FOLDER118_RECOVERY_BINDING')
            if phase!='RESTORED':
                changes.restore()
            changes.finish(False)
        else:
            changes.finish(True)
    if inventory(server)!=expected:
        raise ValueError('FOLDER118_RECOVERY_INVENTORY_CHANGED')
    policy_check=policy(server/'mods',pair/'server.zip',info)
    if policy_check['before']!=policy_check['after']:
        raise ValueError('FOLDER118_RECOVERY_PAIR_CHANGED')
    if active:
        base.core(app,java,'close',root,timeout=15)
    owner=read(root/'owner104',key)
    if owner.get('schema')!='104' or owner.get('profile')!=str(server):
        raise ValueError('FOLDER118_OWNER')
    write(root/'publication75',key,dict(schema='75',run=owner['run'],label=label,release=release))
    for name in ('prepared74','clientonly118','admission82.local','bootstrap76.local','bootstrap76.state',
                 'return120.local','return120.intent'):
        (root/name).unlink(missing_ok=True)
    outcome='PRIOR_RESTORED' if prior else 'TARGET_RETAINED'
    completed=dict(schema='118',run=journal['run'],phase='RESTORED' if prior else 'CLOSED',
                   serial=journal['serial'],at=str(int(time.time()*1000)),label=journal['label'],
                   binding=journal['binding'],reason=outcome,resolvedLabel=label,release=release)
    if prior and not active:
        queued=waiting_intent(journal,binding)
        if queued is not None:
            completed['queuedOffer']=json.dumps(queued,separators=(',',':'))
    write(path,key,completed)
    try:json_write(root/'logs/rollout118.json',completed)
    except OSError:pass
    return outcome
