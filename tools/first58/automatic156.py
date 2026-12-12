"""Owner-local automatic Script publication. Reuse signed pair/consent/install; never bypass participant decisions."""
from pathlib import Path
import hashlib,ipaddress,json,os,re,shutil,tempfile,time,uuid
from urllib.parse import urlsplit
from . import dedicated74 as base,publication79,publication83,publication84,https78
from .common import safe,sha,json_write,valid_mod_name
from .bridge67 import read,write

LIMIT=256*1024*1024

def copy_mods(source,target):
 source=safe(source);target=safe(target)
 if not source.is_dir() or source==target or source in target.parents or target in source.parents:raise ValueError('AUTO156_MODS_SCOPE')
 target.mkdir(parents=True,exist_ok=False);total=0;names=set();receipts={}
 for p in sorted(source.iterdir()):
  if p.suffix.lower()!='.jar':continue
  if p.is_symlink() or not p.is_file() or not valid_mod_name(p.name) or p.name.lower() in names:raise ValueError('AUTO156_MOD_NAME')
  p=safe(p);size=p.stat().st_size
  if not size:raise ValueError('AUTO156_MOD_EMPTY')
  names.add(p.name.lower());total+=size
  if len(names)>256 or total>LIMIT or size>64*1024*1024:raise ValueError('AUTO156_MOD_LIMIT')
  digest=hashlib.sha256();copied=0
  with p.open('rb') as src,(target/p.name).open('xb') as dest:
   while chunk:=src.read(1024*1024):
    copied+=len(chunk)
    if copied>size:raise ValueError('AUTO156_INPUT_CHANGED')
    digest.update(chunk);dest.write(chunk)
  checksum=digest.hexdigest()
  if copied!=size or sha(target/p.name,64*1024*1024)!=checksum:raise ValueError('AUTO156_INPUT_CHANGED')
  receipts[p.name]=checksum
 if not receipts:raise ValueError('AUTO156_EMPTY_MOD_SET')
 after={p.name:sha(p,64*1024*1024) for p in source.iterdir() if p.suffix.lower()=='.jar'}
 if after!=receipts:raise ValueError('AUTO156_INPUT_CHANGED')
 return receipts

def label():return 'auto-'+time.strftime('%Y%m%d-%H%M%S')+'-'+uuid.uuid4().hex[:10]
def job_path(root,job):
 try:parsed=uuid.UUID(job)
 except (ValueError,TypeError,AttributeError):raise ValueError('AUTO156_JOB') from None
 if not parsed.int or str(parsed)!=job:raise ValueError('AUTO156_JOB')
 return safe(root/'automatic156'/job)

def store(root,key,job,data):
 path=job_path(root,job);path.mkdir(parents=True,exist_ok=True)
 write(path/'receipt156',key,{k:str(v) for k,v in data.items()})
 try:json_write(path/'status.json',data)
 except OSError:pass # The signed receipt has already committed the phase.
 return data

def load(root,key,job):return read(job_path(root,job)/'receipt156',key)

def discard_authoring_draft(root,draft):
 try:
  directory=safe(Path(draft))
  if directory.parent==root/'drafts84' and directory.name.startswith('script84-') and directory.is_dir():
   shutil.rmtree(directory)
 except (OSError,ValueError):
  # The signed release and job receipt are already durable.
  pass

def view(root,key):
 p=root/'view75'
 return read(p,key) if p.is_file() else {}
COMMAND_FAILURES={'REJECTED','FAILED','DENIED'}
PRE_ENQUEUE_REFUSALS={'DEDICATED75_BUSY_OR_STALE','DEDICATED75_REQUEST_PENDING','DEDICATED75_OWNER_UNAVAILABLE'}

def submit_retry(submit,root,action,name,**options):
 for delay in (.25,.75,None):
  try:return submit(root,action,name,**options)
  except ValueError as error:
   if delay is None or str(error) not in PRE_ENQUEUE_REFUSALS:raise
   time.sleep(delay)


def command_result(root,key,run,request,state):
 owner=root/'state104'
 if owner.is_file():
  state=read(owner,key)
  if state.get('run')!=run:raise ValueError('AUTO156_STALE_JOB')
 if state and state.get('run',run)!=run:raise ValueError('AUTO156_STALE_JOB')
 if request and (state.get('request') or state.get('lastRequest'))==request:
  return state.get('requestResult',state.get('result','')),state.get('error') or 'AUTO156_COMMAND_REJECTED'
 return '', ''

def wait_command(root,key,run,request,timeout=90):
 deadline=time.monotonic()+timeout
 while time.monotonic()<deadline:
  state=view(root,key)
  result,code=command_result(root,key,run,request,state)
  if result in COMMAND_FAILURES:raise ValueError(code)
  yield state
  time.sleep(.4)
 raise ValueError('AUTO156_COMMAND_TIMEOUT')

def initial_addresses(settings, game, endpoint):
 host=urlsplit(endpoint).hostname
 if not host:
  raise ValueError('AUTO156_DISTRIBUTION_SETUP_REQUIRED')
 if not game:
  game=(f'[{host}]' if ':' in host else host)+':'+settings['port']
 if base.legacy_local_only(settings) and not base.local_routes(game,endpoint):
  raise ValueError('AUTO156_OFFLINE_CLIENT_ROLLOUT_UNAVAILABLE')
 return game,endpoint

def distribution_bind(settings, endpoint):
 host=urlsplit(endpoint).hostname
 if host in {'localhost','127.0.0.1'}:
  return '127.0.0.1'
 if host=='::1':
  return '::1'
 if base.legacy_local_only(settings):
  raise ValueError('AUTO156_OFFLINE_CLIENT_ROLLOUT_UNAVAILABLE')
 try:
  return '::' if ipaddress.ip_address(host).version==6 else '0.0.0.0'
 except ValueError:
  return '0.0.0.0'

def prepare(project,root,snapshot,clientmods,job,game='',endpoint='',side='BOTH',*,cert='',private_key='',bind=''):
 from .inplace104 import lease
 root=safe(root);path=job_path(root,job)
 base.settings(root) # Validate that this is a configured server before creating staging files.
 path.parent.mkdir(parents=True,exist_ok=True)
 with lease(path.parent/(job+'.prepare.lock')):
  return prepare_locked(project,root,snapshot,clientmods,job,game,endpoint,side,cert=cert,private_key=private_key,bind=bind)

def prepare_locked(project,root,snapshot,clientmods,job,game,endpoint,side,*,cert='',private_key='',bind=''):
 s,key=base.settings(root);publication79.available(root,key);path=job_path(root,job)
 if side not in {'CLIENT','SERVER','BOTH'}:raise ValueError('SCRIPT84_SIDE_REQUIRED')
 if (path/'receipt156').exists():
  prior=load(root,key,job)
  if prior.get('run')!=s['run'] or prior.get('snapshot')!=str(safe(snapshot)) or prior.get('side','BOTH')!=side:raise ValueError('AUTO156_JOB_CHANGED')
  return prior
 # Existing signed publication is the source of unchanged files. Initial import alone copies current mods.
 try:seed,_=publication79.baseline(root,key,None,project)
 except ValueError as error:
  if str(error)!='PUBLICATION79_BASELINE_REQUIRED':raise
  seed=None
 if seed is None:
  _,_,tls=https78.load(root)
  endpoint=(tls or {}).get('endpoint') or endpoint or ('https://localhost:8443/' if s.get('deviceRollout') is True else '')
  game,endpoint=initial_addresses(s,game,endpoint)
  if not base.published_port_matches(s, game):
   raise ValueError('AUTO156_GAME_PORT')
  if clientmods is None:
   raise ValueError('AUTO156_CLIENT_SET_REQUIRED')
  with tempfile.TemporaryDirectory(prefix='.import156-',dir=path.parent) as directory:
   staging=Path(directory)
   copy_mods(clientmods,staging/'client');copy_mods(Path(s['profile'])/'mods',staging/'server')
   initial=label();preview=publication83.first(project,root,staging/'client',staging/'server',initial,86400,game,endpoint)
   first=publication83.first(project,root,staging/'client',staging/'server',initial,86400,game,endpoint,preview['ticket'])
   seed=safe(Path(first['path'])/'public')
 elif s.get('deviceRollout') is True and (game or endpoint):
  from .server_route import reconfigure
  seed=reconfigure(project,root,s,key,seed,game,endpoint,cert,private_key,bind)
 name=label();prepared=publication84.run(project,root,'script-prepare',snapshot,side=side,fallback=seed)
 preview=publication84.run(project,root,'script-preview',Path(prepared['draft']),label=name,ttl=86400,fallback=seed)
 created=publication84.run(project,root,'script-author',Path(prepared['draft']),label=name,ttl=86400,ticket=preview['ticket'],fallback=seed)
 ready=store(root,key,job,dict(schema='156',run=s['run'],job=job,label=created['authored'],side=side,snapshot=str(safe(snapshot)),baseline=str(seed.parent),generation=view(root,key).get('generation',''),phase='READY',release=created.get('release',''),created=str(int(time.time()*1000))))
 discard_authoring_draft(root,prepared['draft'])
 return ready

def launch(project,root,job,timeout=420,cert='',private_key='',bind='',*,once=False,autonomous=False):
 from .inplace104 import lease
 root=safe(root);folder=job_path(root,job)
 if not (folder/'receipt156').is_file():raise ValueError('AUTO156_JOB_MISSING')
 with lease(folder/'operation156.lock'):
  try:
   return launch_locked(project,root,job,timeout,cert,private_key,bind,once=once,autonomous=autonomous)
  except ValueError as error:
   if str(error) not in {'REMOTE_OFFER_EXPIRED','FOLDER118_OFFER_EXPIRING','HTTPS78_OFFER_TIME'}:
    raise
   if not renew_ready_offer(project,root,job):
    raise
  return launch_locked(project,root,job,timeout,cert,private_key,bind,once=once,autonomous=autonomous)

def renew_ready_offer(project,root,job):
 s,key=base.settings(root)
 data=load(root,key,job)
 if data.get('run')!=s['run'] or data.get('phase')!='READY' or data.get('stageRequest'):
  return False
 publication79.available(root,key)
 identity=root/'publisher73';releases=root/'releases'
 source=releases/base.label(data['label'])
 helper='com.fixmer.genesis.technology.server.remote.Renewal85'
 offer=publication83.command(project,root,helper,'inspect',identity,source)
 now=int(time.time()*1000)
 if offer['release']!=data['release'] or offer['issued']>now+120000 or offer['expires']-now>=300000:
  return False
 name=label()
 # Renewal verifies the publisher, both immutable mod sets and the signed release head.
 made=publication83.command(project,root,helper,'renew',identity,source,releases,name,86400)
 if made['source']!=data['release'] or made['authored']!=name:
  raise ValueError('AUTO156_RENEWAL_BINDING')
 data.update(label=name,release=made['release'])
 store(root,key,job,data)
 return True

def stage_action(data, once):
 if data.get('autonomous')=='true':
  return 'STAGE_ONCE_WAIT' if once else 'STAGE_AUTO_WAIT'
 return 'STAGE_ONCE' if once else 'STAGE_AUTO' if data.get('ownerAuto')=='true' else 'STAGE'

def launch_locked(project,root,job,timeout=180,cert='',private_key='',bind='',*,once=False,autonomous=False):
 from .dedicated75 import submit
 from .folder118 import COMMIT_RETRY,OFFER_REFUSALS
 root=safe(root);s,key=base.settings(root);data=load(root,key,job)
 if data.get('schema')!='156' or data.get('run')!=s['run'] or data.get('job')!=job:raise ValueError('AUTO156_STALE_JOB')
 if data['phase']!='READY' and (data.get('once')=='true')!=once:
  raise ValueError('TRIAL171_MODE_CHANGED')
 if data['phase']=='COMMITTED':return data
 if data['phase'] in {'HANDED_OFF','COMMIT_QUEUED'} and data.get('ownerAuto')=='true' and data.get('stageRequest'):
  control=json.loads(view(root,key).get('control','{}'))
  if matching_retry(control,data,COMMIT_RETRY):
   data['phase']='WAITING';data.pop('request',None);store(root,key,job,data)
 if data['phase']=='HANDED_OFF':
  return data
 if data['phase'] in {'COMMIT_PENDING','COMMIT_QUEUED'}:
  queued=data.get('request')
  if queued:
   current=view(root,key)
   result,code=command_result(root,key,s['run'],queued,current)
   if result in COMMAND_FAILURES:
    control=json.loads(current.get('control','{}'))
    if result!='REJECTED' or control.get('phase')!='PREPARING' or control.get('release')!=data.get('release') or not data.get('stageRequest'):
     raise ValueError(code)
    # A new explicit Launch may retry a definitively rejected command in the same consent round.
    data['phase']='WAITING';data.pop('request',None);store(root,key,job,data)
   elif result in {'ACCEPTED','COMPLETED'}:
    if data['phase']=='COMMIT_QUEUED':return data
    data['phase']='COMMIT_QUEUED';return store(root,key,job,data)
   elif (root/'request74').is_file():
    request=read(root/'request74',key)
    if all(request.get(k)==v for k,v in dict(run=s['run'],request=queued,action='COMMIT',label=data['label']).items()):
     data['phase']='COMMIT_QUEUED';return store(root,key,job,data)
  if data['phase']=='COMMIT_QUEUED':return data
 if data['phase']=='OFFERING':
  # The previous helper was stopped. Resume only a stage tied to this signed job.
  if not data.get('stageRequest'):
   candidates = []
   if (root/'request74').is_file():
    staged = read(root/'request74',key)
    if staged.get('schema')=='75' and staged.get('run')==s['run'] and staged.get('action')==stage_action(data,once) and staged.get('label')==data['label']:
     candidates.append(staged.get('request',''))
   if data.get('autonomous')=='true' and (root/'rollout118').is_file():
    rollout = read(root/'rollout118',key)
    if rollout.get('run')==s['run'] and rollout.get('label')==data['label'] and rollout.get('release')==data['release']:
     candidates.append(rollout.get('stageRequest',''))
   for nonce in candidates:
    try:valid=uuid.UUID(nonce)
    except ValueError:continue
    if valid.int and str(valid)==nonce:
     data['stageRequest']=nonce
     break
  if data.get('stageRequest'):
   data['phase']='WAITING';store(root,key,job,data)
 if data['phase'] not in {'READY','WAITING'}:raise ValueError('AUTO156_REVIEW_INTERRUPTED_JOB')
 resume=data['phase']=='WAITING'
 if resume and not data.get('stageRequest'):raise ValueError('AUTO156_REVIEW_INTERRUPTED_JOB')
 _,_,tls=https78.load(root)
 if not tls:
  if bool(cert)!=bool(private_key):raise ValueError('HTTPS159_CERT_PAIR_REQUIRED')
  public=root/'releases'/data['label']/'public'
  if not cert or not bind:
   info=https78.public_info(project,s['java'],public,historical=(root/'owner118').is_file())
  if not cert:
   identity=publication83.command(project,root,'com.fixmer.genesis.technology.server.remote.TlsIdentity159',root/'publisher73',root/'tls159',info['endpoint'])
   cert=identity['cert'];private_key=identity['key']
  if not bind:
   bind=distribution_bind(s,info['endpoint'])
  https78.save(project,root,public,Path(cert),Path(private_key),bind,Path(s['java']))
 if tls and tls.get('enabled')=='false':raise ValueError('HTTPS78_DISTRIBUTION_DISABLED')
 deadline=time.monotonic()+90
 while True:
  status=https78.status(root)
  if status.get('state')=='RUNNING_TLS':break
  if status.get('state')=='FAILED':raise ValueError(status.get('code') or 'HTTPS159_LISTENER_FAILED')
  if time.monotonic()>=deadline:raise ValueError('HTTPS159_LISTENER_TIMEOUT')
  time.sleep(.5)
 # First baseline is created automatically but remains a real signed controller selection.
 if not (root/'publication75').is_file():
  baseline=Path(data['baseline']);request=submit_retry(submit,root,'PUBLISH_BASELINE',baseline.name)
  for state in wait_command(root,key,s['run'],request,min(timeout,90)):
   if (root/'publication75').is_file() and read(root/'publication75',key).get('label')==baseline.name:break
 if not resume:
  try:
   control=json.loads(view(root,key).get('control','{}'))
   if not isinstance(control,dict):raise ValueError('Expected an object')
  except ValueError:
   raise ValueError('AUTO156_OWNER_VIEW') from None
  if once and control.get('trial171') is not True:raise ValueError('TRIAL171_NEW_OWNER_REQUIRED')
  data['once']=str(once).lower()
  data['ownerAuto']='true' if once or control.get('autoStage157') is True else 'false'
  if autonomous and control.get('autoOfferWait') is True:
   data['autonomous']='true'
   data['ownerAuto']='true'
  else:
   data.pop('autonomous',None)
 owner_auto=data.get('ownerAuto')=='true'
 observed_control=json.loads(view(root,key).get('control','{}')) if owner_auto and resume else {}
 if matching_retry(observed_control,data,COMMIT_RETRY):
  # Explicit retry joins the same signed round. The controller revalidates the staged release.
  request=submit_retry(submit,root,'COMMIT',data['label'])
  return store(root,key,job,dict(data,phase='COMMIT_QUEUED',request=request))
 data['phase']='OFFERING';store(root,key,job,data)
 try:
  try:
   request=data['stageRequest'] if resume else submit_retry(submit,root,stage_action(data,once),data['label'])
  except ValueError as error:
   # These are pre-enqueue rejections. An I/O failure can have an uncertain outcome.
   if str(error) in PRE_ENQUEUE_REFUSALS:
    data['phase']='READY';store(root,key,job,data)
   raise
  if request:
   data['stageRequest']=request;store(root,key,job,data)
  deadline=time.monotonic()+timeout
  while time.monotonic()<deadline:
   current=view(root,key);control=json.loads(current.get('control','{}'));phase=control.get('phase','')
   result,code=command_result(root,key,s['run'],request,current) if request else ('','')
   if result in COMMAND_FAILURES:
    data['phase']='READY';data.pop('stageRequest',None);store(root,key,job,data)
    raise ValueError(code)
   if (root/'rollout118').is_file():
    rollout=read(root/'rollout118',key)
    if rollout.get('run')==s['run'] and rollout.get('label')==data['label']:
     outcome=rollout.get('phase')
     if outcome=='CANCELLED':
      if rollout.get('stageRequest',request)!=request:
       time.sleep(.5);continue
      reason=rollout.get('reason')
      if reason in OFFER_REFUSALS and rollout.get('release')==data['release']:
       data['phase']='READY';data.pop('stageRequest',None);store(root,key,job,data)
       raise ValueError(reason)
      data['phase']='CANCELLED';store(root,key,job,data)
      raise ValueError('AUTO156_ROUND_CANCELLED')
     if outcome in {'FAILED','RESTORED','INTERRUPTED'}:
      data['phase']=outcome;store(root,key,job,data)
      raise ValueError(rollout.get('reason') or 'AUTO156_ROUND_'+outcome)
     if owner_auto and outcome in {'COMMIT_SEEN','COMMITTED','STOPPED_SAVED','APPLYING_TARGET','STARTING_TARGET','ACTIVE_UPDATED','CLOSED'}:
      data['phase']='COMMIT_QUEUED';return store(root,key,job,data)
     if (data.get('autonomous')=='true' and outcome=='PREPARED' and rollout.get('stageRequest')==request
         and rollout.get('release')==data['release']
         and rollout.get('offerState') in {'OFFERING','WAITING_PLAYERS'}):
      data['phase']='HANDED_OFF'
      return store(root,key,job,data)
   if owner_auto and phase=='PREPARING' and control.get('release')==data.get('release') and control.get('commitError'):
    raise ValueError(control['commitError'])
   if not owner_auto and phase=='PREPARING' and control.get('release')==data.get('release'):
    accepted=int(control.get('accepted',0))-int(control.get('aborted',0));prepared=int(control.get('prepared',0));pending=int(control.get('pending',0))
    if accepted==0 and pending==0:
     submit(root,'CANCEL',data['label'])
     data['phase']='CANCELLED';store(root,key,job,data)
     raise ValueError('AUTO156_NO_ACCEPTANCE')
    if accepted>0 and pending==0 and prepared==accepted:
     # Record before enqueue: interruption must not silently replay the commit.
     nonce=str(uuid.uuid4());data['phase']='COMMIT_PENDING';data['request']=nonce;store(root,key,job,data)
     # A crash after enqueue can be reconciled against the exact signed request.
     try:
      committed=submit_retry(submit,root,'COMMIT',data['label'],request=nonce)
     except ValueError as error:
      if str(error) in PRE_ENQUEUE_REFUSALS:
       data['phase']='WAITING';data.pop('request',None);store(root,key,job,data)
      raise
     if committed!=nonce:raise ValueError('AUTO156_COMMIT_NONCE')
     data['phase']='COMMIT_QUEUED';return store(root,key,job,data)
   time.sleep(.5)
  raise ValueError('AUTO156_WAITING_FOR_CONSENT')
 except Exception:
  # Never auto-cancel a committed update. Record uncertainty for an explicit next operator action.
  if data['phase']=='OFFERING':data['phase']='WAITING';store(root,key,job,data)
  raise


def matching_retry(control,data,retry_codes):
 return (control.get('phase')=='PREPARING' and control.get('release')==data['release']
         and control.get('commitError') in retry_codes|{'FOLDER118_COMMIT_UNCONFIRMED'})


def failure(root,job,error):
 # Diagnostics are not authority: never overwrite the signed phase around an uncertain commit.
 try:
  root=safe(root);_,key=base.settings(root);folder=job_path(root,job);folder.mkdir(parents=True,exist_ok=True)
  prior=load(root,key,job) if (folder/'receipt156').exists() else {}
  code=str(error);code=code if re.fullmatch('[A-Z][A-Z0-9_]{1,120}',code) else 'AUTO156_OPERATION_FAILED'
  json_write(folder/'error.json',dict(job=job,phase=prior.get('phase','PREPARING'),code=code,at=int(time.time()*1000)))
 except Exception:pass
