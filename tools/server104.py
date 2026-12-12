#!/usr/bin/env python3
"""One-button server-folder launcher; the host needs Java21/Python3, not a Minecraft client."""
from pathlib import Path
import argparse,contextlib,errno,json,os,secrets,socket,sys,time,traceback
from first58.common import safe,atomic
from first58.bridge67 import read,write
from first58.inplace104 import root_for,identity,config,current,request,lease,Owner104,error_code,java_path,old
from first58.independent104 import spawn
from first58 import trial171
from first58.linux_job import stopped as stopped_process

def prepare(server,java):
 from first58.legacy_migration import require_folder_owner
 require_folder_owner(server)
 c=config(server,java);root=root_for(server);root.mkdir(mode=0o700,parents=True,exist_ok=True);(root/'logs').mkdir(exist_ok=True);(server/'mods').mkdir(exist_ok=True)
 if not (root/'owner74.key').exists():atomic(root/'owner74.key',secrets.token_bytes(32),new=True)
 identity(server);return c,root

def start(server,app,java):
 _,root=prepare(server,java)
 with lease(root/'start104.lock'):
  try:return start_locked(server,app,java)
  except Exception as error:
   # A transient starter/read error must not misreport a matching, acknowledged live owner.
   try:
    if sys.platform=='linux':
     try:
      with lease(root/'owner104.lock'):pass
     except BlockingIOError:pass
     else:raise error
    key=identity(server)[1];request_record=read(root/'start104',key);answer=read(root/'start104.answer',key);state=current(server)
    if request_record==dict(schema='104',ticket=request_record['ticket'],profile=str(server),app=str(app),java=str(java)) and answer.get('ticket')==request_record['ticket'] and answer.get('result')=='STARTED' and answer.get('run')==state.get('run') and state.get('phase') in {'STARTING','RUNNING','STOPPING','RESTARTING','CHECKING','WAITING_FOR_STOP'}:
     atomic(root/'logs/helper-warning106.log',(type(error).__name__+': '+str(error)+'\n'+''.join(traceback.format_exception(error))).encode('utf-8'));return state
   except Exception:pass
   raise

def start_locked(server,app,java):
 c,root=prepare(server,java)
 # Never interpret a historical PID as ownership of a process.
 deadline=time.monotonic()+15
 while True:
  try:
   with lease(root/'owner104.lock'):pass
   break
  except OSError as error:
   if not isinstance(error,BlockingIOError) and not (os.name=='nt' and error.errno==errno.EACCES):raise
   state=current(server)
   if state['phase']!='STOPPED':return state
   if time.monotonic()>=deadline:raise ValueError('SERVER107_FOLDER_IN_USE') from error
   time.sleep(.1)
 key=identity(server)[1]
 if pending_recovery(root,key):recover_prepared_locked(server,app,java,c,root,key)
 with stopped_process(root,key),minecraft_port(c):pass
 ticket=__import__('uuid').uuid4().hex;write(root/'start104',key,dict(schema='104',ticket=ticket,profile=str(server),app=str(app),java=str(java)))
 spawn([sys.executable,str(app/'tools/server104.py'),str(app),'run',str(server),'--java',str(java),'--ticket',ticket],server)
 answer_path=root/'start104.answer'
 deadline=time.monotonic()+30
 while time.monotonic()<deadline:
  try:
   if answer_path.exists():
    answer=read(answer_path,key)
    if answer.get('ticket')==ticket:
     if answer.get('result')!='STARTED':raise ValueError(answer.get('error','SERVER104_START_FAILED'))
     return current(server)
  except (FileNotFoundError,PermissionError):pass
  time.sleep(.1)
 raise ValueError('SERVER104_OWNER_ACK_TIMEOUT')

@contextlib.contextmanager
def minecraft_port(configured):
 bind=configured['bind']
 with socket.socket(socket.AF_INET6 if ':' in bind else socket.AF_INET,socket.SOCK_STREAM) as sock:
  if os.name=='nt':sock.setsockopt(socket.SOL_SOCKET,socket.SO_EXCLUSIVEADDRUSE,1)
  try:sock.bind((bind or '0.0.0.0',int(configured['port'])))
  except OSError:raise ValueError('SERVER104_PORT_BUSY') from None
  yield

def pending_recovery(root,key):
 from first58.folder118 import recovery_pending
 return trial171.running(root) or (root/'change104').exists() or recovery_pending(root,key)

def recover_prepared_locked(server,app,java,c,root,key):
 from first58.prepared161 import recover_stopped
 with lease(root/'owner104.lock'),lease(root/'game104.lock'),lease(root/'prepare118.lock'),stopped_process(root,key),minecraft_port(c):
  if trial171.running(root):
   trial171.restore(server,root,key,app,java)
   return 'TRIAL_RETURNED'
  with old.stopped_world(server,c['level']):
   return recover_stopped(server,app,java,root,key,c['level'])

def recover_prepared(server,app,java):
 if not root_for(server).exists():return 'NO_PENDING_CHANGE'
 root,key=identity(server)
 with lease(root/'start104.lock'):
  if not pending_recovery(root,key):return 'NO_PENDING_CHANGE'
  return recover_prepared_locked(server,app,java,config(server,java),root,key)

def run(server,app,java,ticket):
 if sys.platform!='linux':
  from first58.dedicated75 import independent_owner
  independent_owner()
 c,root=prepare(server,java);_,key=identity(server)
 with lease(root/'owner104.lock'):
  start_record=read(root/'start104',key)
  if start_record!=dict(schema='104',ticket=ticket,profile=str(server),app=str(app),java=str(java)):raise ValueError('SERVER104_START_BINDING')
  # Another old game may still own the real folder even after its controller went away.
  with lease(root/'game104.lock'),stopped_process(root,key):
   if trial171.running(root):trial171.restore(server,root,key,app,java)
   else:
    with old.stopped_world(server,c['level']):pass
  owner=Owner104(server,app,java)
  from first58.folder118 import initialize as initialize_rollout118
  owner.rollout118=initialize_rollout118(owner)
  owner.report('STARTING');write(root/'start104.answer',key,dict(schema='104',ticket=ticket,result='STARTED',error='',run=owner.run))
  try:owner.run_loop()
  except BaseException as error:
   owner.hold_live(error_code(error))
   if owner.phase not in {'RECOVERY_REQUIRED','BOOTSTRAP_FAILED_RESTORED'}:owner.report('FAILED',error_code(error))
   traceback.print_exc();raise
  finally:owner.close()

def main():
 if sys.platform=='linux':os.umask(0o077)
 p=argparse.ArgumentParser();p.add_argument('app',type=Path);p.add_argument('action',choices=['recover-prepared','start','run','auto106','watch106','status','restart','stop','acknowledge']);p.add_argument('server',type=Path);p.add_argument('--java',type=Path);p.add_argument('--ticket');a=p.parse_args();app=safe(a.app);server=safe(a.server);root=root_for(server)
 if a.action=='recover-prepared':
  if a.java is None:raise ValueError('SERVER104_JAVA_REQUIRED')
  print(json.dumps(dict(phase=recover_prepared(server,app,java_path(a.java))),separators=(',',':')));return
 if a.action=='status':print(json.dumps(current(server),ensure_ascii=False));return
 if a.action in {'restart','stop'}:print(json.dumps(request(server,'RESTART' if a.action=='restart' else 'SHUTDOWN')));return
 if a.action=='acknowledge':
  c=config(server,java_path(a.java)) if a.java else None
  if c is None:raise ValueError('SERVER104_JAVA_REQUIRED')
  from first58.folder118 import recover118,recovery_pending
  _,key=identity(server)
  with lease(root/'start104.lock'),lease(root/'owner104.lock'),lease(root/'game104.lock'),lease(root/'prepare118.lock'),stopped_process(root,key),minecraft_port(c),old.stopped_world(server,c['level']):
   paired=recovery_pending(root,key)
   if trial171.running(root) or (root/'change104').exists() and not paired:raise ValueError('SERVER105_RECOVERY_PENDING')
   review=read(root/'review104',key)
   if review.get('schema')!='104':raise ValueError('SERVER105_REVIEW_RECORD')
   d=current(server)
   if d.get('phase') not in {'RECOVERY_REQUIRED','STOPPED','FAILED','BOOTSTRAP_FAILED_RESTORED','OWNER_UNAVAILABLE'} or d.get('schema')!='104':raise ValueError('SERVER105_NO_REVIEW')
   if paired:recover118(app,server,c['java'],reviewed=True,locked_level=c['level'])
   d.update(phase='STOPPED',error='',busy='false',updated=str(int(time.time()*1000)))
   write(root/'state104',key,d);(root/'review104').unlink()
  print('{"phase":"ACKNOWLEDGED"}');return
 if a.java is None:raise ValueError('SERVER104_JAVA_REQUIRED')
 java=java_path(a.java)
 if a.action=='auto106':
  prepare(server,java)
  spawn([sys.executable,str(app/'tools/server104.py'),str(app),'watch106',str(server),'--java',str(java),'--ticket',a.ticket],server);return
 if a.action=='watch106':
  from first58.auto106 import entry
  entry(server,app,java,a.ticket);return
 if a.action=='start':print(json.dumps(start(server,app,java),ensure_ascii=False));return
 (root/'logs').mkdir(parents=True,exist_ok=True)
 original_out,original_err=sys.stdout,sys.stderr
 with (root/'logs/controller.log').open('a',encoding='utf-8',buffering=1) as log:
  sys.stdout=log;sys.stderr=log
  try:run(server,app,java,a.ticket)
  except BaseException as error:
   print(error_code(error));traceback.print_exc()
   try:
    _,key=identity(server);write(root/'start104.answer',key,dict(schema='104',ticket=a.ticket or '',result='FAILED',error=error_code(error)))
   except Exception:pass
   raise
  finally:sys.stdout,sys.stderr=original_out,original_err
if __name__=='__main__':
 try:main()
 except Exception as error:
  try:
   # Preserve the actual exception even before owner/controller logging was initialized.
   args=sys.argv
   if len(args)>3:
    profile=safe(Path(args[3]));logs=root_for(profile)/'logs'
    if logs.is_dir():atomic(logs/'helper-error106.log',(type(error).__name__+': '+str(error)+'\n'+''.join(traceback.format_exception(error))).encode('utf-8'))
  except Exception:pass
  try:traceback.print_exc(file=sys.stderr)
  except Exception:pass
  try:print(error_code(error),file=sys.stderr)
  except Exception:pass
  raise SystemExit(2)
