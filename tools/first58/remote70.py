"""External one-client remote updater. Source is read-only; only new children belong to its Job.
No server control, unknown PID kill, LIVE install or world copy. Failed candidates return once to an isolated old-code menu.
"""
from contextlib import contextmanager
from pathlib import Path
import json,os,re,secrets,shutil,subprocess,time,uuid
from .auth89 import AuthError
from .common import safe,atomic,json_read,json_write,inventory,sha,clone
from .bridge67 import read as read_signed,write as write_signed
from .capture import read_client
from .session61 import consume,for_mode,AUTH_MODES
from .wizard_model import client_details,SetupError
from .runtime import core_classpath
from .desktop66 import live_client_snapshot
from .launch62 import snapshot,runtime,wrap_long
from .native70 import SourceLease70,native_probe,environment
from .windows_job import WindowsJob
from .install70 import policy,files,promote_remote_mods,verify_staged_mods,write_verified_mods
from .diagnostics63 import failure_data,PilotFailure
from .preflight87 import public_report

PHASES={'VALIDATING','PREPARING','READY','ARMING','ARMED','STARTING','CONNECTING','ACTIVE','COMPLETE','CANCELLED','FAILED','WAITING_SERVER','RETURNING','RESTORED','RESTORED_CONNECTED'}
FIELDS={'schema','request','pid','birth','profile','account','neoforge','cache','candidate','authMode'}

def request(folder):
 r=json_read(folder/'request70.json',16384)
 if set(r) not in (FIELDS,FIELDS|{'auth89'}) or 'auth89' in r and r['auth89'] is not True or r['schema']!=70 or str(uuid.UUID(r['request']))!=r['request'] or type(r['pid']) is not int or not 0<r['pid']<=0xffffffff or type(r['birth']) is not int or r['birth']<=0:raise ValueError('REMOTE70_REQUEST')
 if r['authMode'] not in AUTH_MODES or r['authMode']=='DEVICE_OFFLINE' and r.get('auth89') is not True or not re.fullmatch(r'21\.1\.[0-9]{1,6}',r['neoforge']):raise ValueError('REMOTE70_REQUEST')
 for name in ('profile','cache','candidate'):
  if not isinstance(r[name],str) or len(r[name])>4096 or not Path(r[name]).is_absolute():raise ValueError('REMOTE70_REQUEST')
 uuid.UUID(r['account']);return r

def action(folder,request):
 p=folder/'command70.json'
 if not p.exists():return None
 d=json_read(p,4096)
 if set(d)!={'schema','request','action'} or d['schema']!=70 or d['request']!=request or d['action'] not in {'ARM','COMMIT','CANCEL'}:raise ValueError('REMOTE70_COMMAND')
 return d['action']

REASONS={
 'ADMISSION82_WAIT_TIMEOUT':'Моды установлены, но сервер не подтвердил допуск за три минуты. Новое подключение остановлено.',
 'PROFILE93_CAPSULE_CHANGED':'Файл служебного агента текущего runClient изменился. Пересобери MaRed и запусти клиент заново.',
 'REMOTE70_LAUNCH_PROFILE':'Команда запуска клиента не подходит для переноса. Проверь параметры runClient и внешние агенты или папки модов.',
 'CONTROL73_WAIT_TIMEOUT':'Сервер не подтвердил готовность обновления за отведённое время.',
 'REMOTE70_JOIN_TIMEOUT':'Новый клиент запустился, но вход на сервер не подтвердился за три минуты.', 
 'RETURN119_CHILD_BUSY':'Новая игра ещё не завершилась. Возврат остановлен, чтобы не запускать две игры одновременно.',
 'RETURN119_ADAPTER_REQUIRED':'Исходный Genesis не поддерживает автоматический возврат. Запусти сохранённый исходный профиль через лаунчер.',
 'RETURN119_MENU_TIMEOUT':'Прежняя версия не подтвердила показ меню. Повторный автоматический запуск остановлен; журналы сохранены.',
 'RETURN119_ARGUMENTS':'Не удалось безопасно убрать параметры быстрого входа. Запусти исходный профиль через лаунчер.',
 'AUTH89_SESSION_CHANGED':'Сессия обновилась во время проверки. Повтори подготовку: игра продолжает работать, её данные входа не подменялись.',
 'AUTH89_LOGIN_REQUIRED':'Сервис Minecraft отклонил текущую online-сессию. Войди заново через свой лаунчер в тот же аккаунт, затем проверь обновление снова.',
 'AUTH89_PROFILE_REQUIRED':'Сервис не подтвердил профиль Minecraft этого аккаунта. Проверь вход и профиль в обычном лаунчере.',
 'AUTH89_ACCOUNT_CHANGED':'Аккаунт или имя текущей сессии изменились. Подготовь обновление заново из нужного аккаунта.',
 'AUTH89_SESSION':'Данные текущей сессии непригодны. Для VSCode выбери локальный offline; для online-сервера войди через лаунчер.',
 'AUTH89_UNAVAILABLE':'Сервис проверки сессии недоступен. Восстанови интернет и повтори подготовку; online не переключается в offline автоматически.',
 'AUTH89_RESPONSE':'Сервис вернул неподтверждённые данные профиля. Повтори позже или проверь вход через лаунчер.',
 'AUTH89_HANDOFF_TIMEOUT':'Работающая игра не подтвердила свежую сессию. Дождись её отклика и повтори подготовку.',
 'AUTH89_BINDING':'Ответ сессии относится к другому запуску или запросу. Подготовь обновление заново.',
 'AUTH89_NEW_OWNER_REQUIRED':'Для свежей сессии нужен клиент и установщик89. Начни новый цикл из обычной игры с обновлённым Genesis.',

 'PREFLIGHT87_DISK_SPACE':'Недостаточно свободного места для новой копии клиента. Освободи место на диске установщика и повтори подготовку.',
 'PREFLIGHT87_WRITE_ACCESS':'Нет доступа на запись в папку установщика. Проверь права и защиту папок, затем повтори подготовку.',
 'PREFLIGHT87_READ_ACCESS':'Не удалось прочитать файл профиля. Возможно, его удерживает другой процесс. Повтори подготовку после завершения записи.',
 'PREFLIGHT87_LINKED_PATH':'Профиль содержит ссылку, junction или перенаправленный путь. Нужен обычный профиль без таких перенаправлений.',
 'PREFLIGHT87_PROFILE_LIMIT':'Копируемая часть профиля превышает ограничения по размеру, числу файлов или глубине.',
 'PREFLIGHT87_SPECIAL_FILE':'В профиле обнаружен неподдерживаемый тип файла. Подготовка остановлена.',
 'PREFLIGHT87_INPUT':'Не удалось согласовать параметры копии и проверенного пакета. Проверь выпуск заново.',
 'PREFLIGHT87_IO':'Не удалось проверить файловую систему. Повтори подготовку и открой безопасный отчёт.',

 'BOOTSTRAP86_CONTEXT_CHANGED':'Сервер сменил сессию или выпуск. Повтори проверку подключения; прежнее подтверждение не переносится на другой сервер.',
 'BOOTSTRAP86_ROLLBACK':'Публикация откатилась или изменилась с тем же номером. Подключение остановлено.',
 'BOOTSTRAP86_REFRESH_FAILED':'Не удалось подтвердить свежий выпуск с тем же составом. Повтори проверку подключения; новые файлы без согласия не устанавливались.',
 'BOOTSTRAP86_CONTENT_CHANGED':'Состав модов изменился. Нужно заново проверить обновление и согласиться на новый состав.',
 'BOOTSTRAP86_PRIVATE_ROUND':'Этот переход связан с решением сервера. Его нельзя заменить обычным подключением.',
 'ADMISSION82_RUNTIME_REQUIRED':'Обновлённый клиент ещё не подтвердил фактическую загрузку модов. Подключение не разрешено.',
 'ADMISSION82_UNAVAILABLE':'Нет свежего допуска на вход. Установленные моды сохранены; сервер мог ещё не завершить переход.',
 'ADMISSION82_ROLLBACK':'Подтверждение входа изменилось или устарело. Повторное подключение приостановлено.',
 'BOOTSTRAP76_OWNER_BUSY':'Этот аккаунт уже обновляется другим живым владельцем. Вернись в его игру или штатно закрой тот установщик.',
 'BOOTSTRAP76_CHANGED':'Сервер сменил выпуск. Исходная игра не закрыта; проверь обновление заново.',
 'BOOTSTRAP76_UNAVAILABLE':'Нет свежего подтверждения серверного выпуска. Повтори проверку, когда сервер станет доступен.',

 "CONTROL73_CANCELLED":"Обновление отменено или раунд закрыт сервером.",
 "CONTROL73_NOT_COMMITTED":"Сервер ещё не подтвердил перезапуск.",
 "CONTROL73_BINDING":"Пакет или аккаунт не соответствует предложению сервера.",
 "CONTROL73_INVENTORY":"После установки набор файлов отличается от подтверждённого.",
 "CONTROL73_PIN":"Ключ контроллера отличается от доверенного издателя.",
 'Для online-теста нужен вход через online-аккаунт. Для VSCode выбери локальный offline-тест.':'Для VSCode выбери «Локальный offline». Для публичного online-сервера нужен вход через лаунчер.',
 'REMOTE70_JAVA21':'Для исходного и нового клиента нужен JDK21.',
 'REMOTE70_NESTED_MODS':'Обнаружена вложенная папка в mods. Первый установщик поддерживает только обычные JAR верхнего уровня.',
 'REMOTE70_ARGUMENTS':'Команда запуска содержит неподдерживаемое перенаправление профиля или agent.',
 'REMOTE70_SOURCE_CHANGED':'Исходный набор модов изменился. Подготовь установку заново.',
 'REMOTE70_BOOTSTRAP':'Не найден один подходящий MaRed70. Обнови клиент до70 и открой установку заново.',
 'REMOTE70_BOOTSTRAP_CHANGE':'Пакет пытается заменить MaRed. Его обновление требует отдельного шага.',
 'REMOTE70_SOURCE_EXIT':'Исходный клиент не завершился штатно. Новая игра не запускается.',
 'REMOTE70_MANAGED':'Эта игра уже имеет владельца. Первый переход выполняется из обычного клиента.',
 'REMOTE70_OFFLINE':'Локальный offline разрешён только для localhost/127.0.0.1/[::1].',
 'CONTROL73_DEVICE_REQUIRED':'Для этого сервера нужно согласиться на обновление в игре с доверенного устройства.',
 'REMOTE70_DEVICE_JOIN':'Сервер не подтвердил ключ устройства после входа. Проверь доверие устройства и открой восстановление установки.',
 'REMOTE70_CANDIDATE':'Проверка пакета или его актуальности не прошла. Открой сетевую панель и проверь выпуск заново.',
 'REMOTE70_PACKAGE_CHANGED':'Подготовленный пакет изменился. Установка остановлена.',
 'REMOTE70_NATIVE_PROBE':'Windows не подтвердила управление деревом процессов. Исходный клиент не закрыт.',
 'REMOTE70_WINDOWS':'Для первого внешнего установщика нужна Windows x64.',
 'REMOTE70_MOD_METADATA':'Моды имеют неподдерживаемые метаданные или конфликтующие modId.',
 'REMOTE70_LOADER_CHANGE':'Пакет не может заменять Minecraft/NeoForge.',
 'REMOTE70_READY':'Клиент не подтвердил фактическую загрузку нужных модов.',
 'REMOTE70_CHILD_ERROR':'Новая игра завершилась с ошибкой. Исходный профиль не изменён.',
 'REMOTE70_SOURCE_IDENTITY':'Исходный процесс сменился или недоступен. Открой установку заново.',
 'REMOTE70_CONFIRM_EXPIRED':'Время подтверждения истекло. Подготовь установку заново.'}

class Worker:
 def __init__(self,folder,lease_factory=SourceLease70,job_factory=WindowsJob):
  self.folder=safe(folder);self.r=request(self.folder);self.id=self.r['request'];self.lease_factory=lease_factory;self.job_factory=job_factory;self.lease=None;self.job=None;self.phase='VALIDATING';self.seq=0;self.root=self.folder/'run';self.spec=None;self.key=None;self.config=None;self.pending_command=None;self.failure_reason='';self.received_source=False;self.world_ready119=False;self.return_attempt119=False;self.returning119=False;self.return_result119=None
 def state(self,phase):
  if phase not in PHASES:raise ValueError('REMOTE70_PHASE')
  self.phase=phase;value={'schema':70,'request':self.id,'phase':phase,'reportDirectory':str(self.root if self.root.exists() else self.folder),'failureReason':self.failure_reason}
  if getattr(self,'return_result119',None) is not None:value['return119']=dict(self.return_result119)
  if hasattr(self,'approved'):value['delta']=self.approved['delta'];value['bootstrapPreserved']=len(self.approved['bootstrap'])
  metrics=public_report(getattr(self,'preflight87',None))
  if metrics:value['preflight87']=metrics
  if isinstance(getattr(self,'auth89',None),dict):value['auth89']=self.auth89
  json_write(self.folder/'state70.json',value)
  if self.root.exists():json_write(self.root/'report.json',{'schema':70,'phase':phase,'sourceModified':False,'serverControlled':False,'request':self.id,'reason':self.failure_reason,**({'return119':dict(self.return_result119)} if getattr(self,'return_result119',None) is not None else {}),**({'preflight87':metrics} if metrics else {})})
 def cancelled(self):return action(self.folder,self.id)=='CANCEL'
 def require_source(self):
  if self.cancelled():raise InterruptedError('REMOTE70_CANCELLED')
  if self.lease.closed():raise ValueError('REMOTE70_SOURCE_EXIT')
 def verify_remote(self):
  r=self.r;result=subprocess.run([self.spec['clientCommand'][0],'-XX:-UsePerfData','-cp',str(core_classpath(self.folder)),'com.fixmer.genesis.technology.server.remote.RemoteInstallCli70','verify',r['cache'],r['candidate'],'1.21.1',r['neoforge']],capture_output=True,text=True,timeout=180,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
  if result.returncode:
   if hasattr(self,'info') and hasattr(self,'approved') and self.config is None and (safe(r['candidate'])/'bootstrap76.cfg').is_file() and not (self.folder/'control73.cfg').exists() and not (self.root/'control73.cfg').exists():
    from .rebind86 import refresh
    return refresh(self)
   raise ValueError('REMOTE70_CANDIDATE')
  value=json.loads(result.stdout)
  if set(value)!={'game','distribution','endpoint','release','archiveSha256','files','installAuthority'} or value['installAuthority'] is not False:raise ValueError('REMOTE70_CANDIDATE')
  return value
 def prepare(self):
  self.state('VALIDATING');r=self.r;self.lease=self.lease_factory(r['pid'],r['birth']);self.require_source()
  session=consume(self.folder,self.folder/'client-session61.json',r['pid'],r['profile'],r['account'],allow_offline=True)
  argv,profile=read_client(r['pid'],r['profile'],session.get('cwd'))
  try:
   argv,account=for_mode(argv,session,r['authMode'])
   details=client_details(argv,profile,account,r['neoforge'],auth_mode=r['authMode'],dev_mods=session.get('devMods',''))
  except SetupError as error:
   raise ValueError('REMOTE70_LAUNCH_PROFILE') from error
  self.spec={'clientCommand':details['argv']};self.account=account;self.source=safe(profile);self.baseline=files(profile/'mods');self.info=self.verify_remote()
  from .bootstrap76 import ApplyLease76
  self.apply_lease76=ApplyLease76(r['cache'],self.account,self.info['game'],self.info['endpoint'],self.info.get('distribution'))
  if r['authMode']=='LOCAL_OFFLINE' and self.info['game'].rsplit(':',1)[0] not in {'localhost','127.0.0.1','[::1]'}:raise ValueError('REMOTE70_OFFLINE')
  if self.source==self.folder or self.source in self.folder.parents or self.folder in self.source.parents:raise ValueError('REMOTE70_SOURCE_CHANGED')
  self.root.mkdir();(self.root/'generations').mkdir();self.key=secrets.token_bytes(32);atomic(self.root/'channel.key',self.key,new=True);self.state('PREPARING')
  source_java=argv[0];version=subprocess.run([source_java,'-version'],capture_output=True,text=True,timeout=15,creationflags=getattr(subprocess,'CREATE_NO_WINDOW',0))
  if version.returncode or not re.search(r'version "21(?:\.|\")',version.stderr+version.stdout):raise ValueError('REMOTE70_JAVA21')
  self.argv(argv) # reject redirect/agent flags before closing the source client
  if details.get('devModClasses'):
   dev_spec={'clientCommand':argv,'devModClasses':details['devModClasses']};frozen=snapshot(dev_spec,self.root/'dev-snapshot',core_classpath(self.folder));self.spec['clientCommand']=frozen.pop('argv');self.spec['devSnapshot']={**frozen,'source':str(self.root/'dev-snapshot')}
   if not any((self.root/'dev-snapshot'/'mods'/group/'com/fixmer/mared/technology/server/firstlaunch/RemoteClient70.class').is_file() for group,_ in frozen['roots']):raise ValueError('REMOTE70_BOOTSTRAP')
  self.archive=self.root/'candidate.zip';shutil.copyfile(safe(r['candidate'])/'client.zip',self.archive)
  if sha(self.archive,300*1024*1024)!=self.info['archiveSha256']:raise ValueError('REMOTE70_PACKAGE_CHANGED')
  self.approved=policy(self.source/'mods',self.archive,self.info,bool(self.spec.get('devSnapshot')))
  self.check_storage87();self.reserve_report87();self.stage_mods()
  native_probe(self.folder,source_java,self.root);self.require_source();from .control73 import prepare
  from .auth89 import check
  prepare(self,before_ready=check)
  self.state('READY')
 def argv(self,argv):
  if argv.count('--gameDir')!=1 or argv[argv.index('--gameDir')+1]!='{profile}':raise ValueError('REMOTE70_ARGUMENTS')
  for arg in argv[1:]:
   if re.search(r'(?:^|[\s\"])(?:-Duser\.dir=|-Dfml\.modFolders=|-javaagent:|-agentlib:|-agentpath:|--universe(?:[=\s]|$)|--world(?:[=\s]|$))',arg) or arg.startswith('@'):raise ValueError('REMOTE70_ARGUMENTS')
  return argv
 def wait_action(self,wanted,seconds=900):
  until=time.monotonic()+seconds
  while time.monotonic()<until:
   observed=action(self.folder,self.id)
   if observed=='CANCEL':raise InterruptedError('REMOTE70_CANCELLED')
   if self.lease.closed():
    # COMMIT is written before shutdown, but can race the first read.
    if wanted=='COMMIT':
     observed=action(self.folder,self.id)
     if observed=='CANCEL':raise InterruptedError('REMOTE70_CANCELLED')
     if observed==wanted:return
    raise ValueError('REMOTE70_SOURCE_EXIT')
   if observed==wanted:return
   time.sleep(.1)
  raise ValueError('REMOTE70_CONFIRM_EXPIRED')
 def check_storage87(self,*,probe_reads=True):
  from .preflight87 import assess
  def progress(value):
   self.preflight87=value;self.state(self.phase)
  self.preflight87=assess(self.source,self.root,self.info,self.approved,self.archive,Path(self.spec['devSnapshot']['source']) if self.spec.get('devSnapshot') else None,self.cancelled,progress,probe_reads=probe_reads)
  return self.preflight87
 def refresh_storage87(self,*,probe_reads=True):
  from .preflight87 import PreparationError,refresh
  report=getattr(self,'preflight87',None)
  if not report or report['stage']!='CHECKED':
   return self.check_storage87(probe_reads=probe_reads)
  try:
   self.preflight87=refresh(report,self.root,self.cancelled)
  except PreparationError as error:
   self.preflight87=error.report
   self.state(self.phase)
   raise
  self.state(self.phase)
  return self.preflight87

 def reserve_report87(self):
  if getattr(self,'report_reserve87',False):return
  p=safe(self.root/'report-reserve87')
  try:
   with p.open('xb') as stream:
    self.report_reserve87=True;stream.write(bytes(256*1024));stream.flush();os.fsync(stream.fileno())
  except OSError:
   self.release_report87();raise
 def release_report87(self):
  if getattr(self,'report_reserve87',False):
   try:safe(self.root/'report-reserve87').unlink(missing_ok=True)
   except (OSError,ValueError):pass
   self.report_reserve87=False
 def stage_mods(self):
  target=self.root/'prepared-mods70'
  with self.timed_update_step('stage-mods-before-commit'):
   write_verified_mods(self.source/'mods',target,self.archive,self.info,self.approved,self.cancelled)
  self.staged_mods=target
  self.require_source()

 def discard_staged_mods(self):
  staged=getattr(self,'staged_mods',None)
  if staged is not None:
   shutil.rmtree(staged,ignore_errors=True)
   self.staged_mods=None

 def discard_successful_snapshot_files(self):
  if not getattr(self,'world_ready119',False) or self.phase!='ACTIVE' or getattr(self,'returning119',False):return
  # Only the private copy for this attempt. The shared cache and profile
  # generations can still be needed by the next update or by the player.
  archive=self.root/'candidate.zip'
  if getattr(self,'archive',None)!=archive:return
  try:safe(archive).unlink(missing_ok=True)
  except (OSError,ValueError):pass

 def final_check(self):
  self.require_source()
  with self.timed_update_step('final-storage-check'):
   self.refresh_storage87()
  from .auth89 import check
  with self.timed_update_step('final-auth-check'):
   check(self)
  remote=self.verify_remote()
  if getattr(self,'gate73',None):self.gate73.check()
  if remote!=self.info or sha(self.archive,300*1024*1024)!=self.info['archiveSha256'] or files(self.source/'mods')!=self.baseline:raise ValueError('REMOTE70_SOURCE_CHANGED')
  verify_staged_mods(self.staged_mods,self.approved['after'])
  self.require_source()
 def build(self):
  if not self.lease.closed() or not self.lease.normal():raise ValueError('REMOTE70_SOURCE_EXIT')
  if files(self.source/'mods')!=self.baseline:raise ValueError('REMOTE70_SOURCE_CHANGED')
  with self.timed_update_step('closed-profile-space-check'):
   storage=self.refresh_storage87(probe_reads=False)
  from .preflight87 import copy_budget
  profile=self.root/'generations/client-1.building'
  with self.timed_update_step('copy-client-profile'):
   live_client_snapshot(self.source,profile,self.cancelled,excluded={'mods','mods.before70','remote70-temp'},closed=True,charge=copy_budget(storage) if storage else None)
  dev=self.spec.get('devSnapshot')
  owned_dev=dev is not None and Path(dev['source'])==self.root/'dev-snapshot'
  if dev and not owned_dev:
   with self.timed_update_step('copy-dev-snapshot'):
    clone(Path(dev['source']),profile/'.genesis-dev62')
  if self.cancelled():raise InterruptedError('REMOTE70_CANCELLED')
  from .approval120 import issue
  from .install70 import approval_seal120
  issue(self.root,'REMOTE',self.id,approval_seal120(self.info,self.approved))
  expected=promote_remote_mods(profile,self.staged_mods,self.info,self.approved,self.id)
  self.config={'run':self.id,'account':self.account,'game':self.info['game'],'inventory':expected,'minecraft':'1.21.1','neoforge':self.r['neoforge'],'devHash':self.spec.get('devSnapshot',{}).get('hash','none')}
  if self.r.get('auth89') is True:self.config['authMode']=self.r['authMode']
  if self.r.get('authMode')=='DEVICE_OFFLINE' and (self.root/'control73.cfg').is_file():
   from .control73 import device_binding
   self.config.update(device_binding(self))
  write_signed(self.root/'session70',self.key,self.config);write_signed(profile/'remote70.marker',self.key,self.config);profile.rename(self.root/'generations/client-1')
  if dev:
   frozen=safe(self.root/'generations/client-1/.genesis-dev62')
   if owned_dev:
    with self.timed_update_step('move-dev-snapshot'):
     safe(Path(dev['source'])).rename(frozen)
   # Rollback and subsequent updates read the snapshot from this generation.
   # Assign only after the move/copy succeeded.
   self.spec=dict(self.spec,devSnapshot=dict(dev,source=str(frozen)))
  json_write(self.root/'launch-private70.json',self.spec,new=True)
 def start(self):
  self.auth_cache89=None
  profile=self.root/'generations/client-1';env=environment(self.spec['clientCommand'][0],profile);env.update(runtime(profile,self.spec));env.update({'GENESIS_REMOTE70_ROOT':str(self.root),'GENESIS_REMOTE70_RUN':self.id})
  # A restored profile can contain JARs beyond MAX_PATH even when the game directory itself fits.
  from .return119 import copy_path
  io_profile=copy_path(profile) if self.config.get('return119')=='MENU_ONLY' else profile
  if inventory(io_profile)!=self.config['inventory'] or read_signed(io_profile/'remote70.marker',self.key)!=self.config:raise ValueError('REMOTE70_SOURCE_CHANGED')
  argv=[s.replace('{profile}',str(profile)) for s in self.argv(self.spec['clientCommand'])];self.job=self.job_factory(wrap_long(argv,profile),profile,env,self.root/'client.log')
 def command(self,phase):
  self.seq+=1;command={'run':self.id,'account':self.account,'inventory':self.config['inventory'],'phase':phase,'sequence':str(self.seq),'request':str(uuid.uuid4())};write_signed(self.root/'client.command',self.key,command);self.pending_command=command;return command
 def status(self):
  if not (self.root/'client.status').exists():return None
  value=read_signed(self.root/'client.status',self.key)
  if set(value)!={'run','account','inventory','phase','sequence','request'} or any(value[k]!=self.config[k] for k in ('run','account','inventory')) or value['phase']=='ERROR':raise ValueError('REMOTE70_CHILD_ERROR')
  return value
 def has_status(self,phase):
  status=self.status()
  return status is not None and status['phase']==phase
 def wait(self,condition,seconds,code,allow_cancel=True):
  until=time.monotonic()+seconds
  while time.monotonic()<until:
   if allow_cancel and self.cancelled():raise InterruptedError('REMOTE70_CANCELLED')
   if self.job:
    state=self.job.status()
    if state['logFailed'] or state['rootExited'] and not getattr(self,'stopping119',False):raise ValueError('REMOTE70_CHILD_ERROR')
   value=condition()
   if value:return value
   time.sleep(.1)
  raise ValueError(code)
 def join(self,notify,cancel,ask):
  controlled=getattr(getattr(self,'gate73',None),'automatic73',False) is True
  command=None;deadline=time.monotonic()+(180 if controlled else 30);failures=0;next_try=0;self.state('CONNECTING')
  while True:
   gate120=getattr(self,"gate73",None)
   if gate120 and hasattr(gate120,"heartbeat120"):gate120.heartbeat120()
   if cancel() or self.cancelled():self.command('CANCEL');notify('RECONNECT_CANCELLED');return False
   state=self.job.status()
   if state['logFailed'] or state['rootExited']:raise ValueError('REMOTE70_CHILD_ERROR')
   result=self.status() if command else None
   if result and all(result[k]==command[k] for k in ('sequence','request')):
    if result['phase']=='WORLD_FRAME_READY':self.world_ready119=True;notify('WORLD_READY');self.command('FOCUS');return True
    if result['phase']=='DEVICE_JOIN_REFUSED':raise ValueError('REMOTE70_DEVICE_JOIN')
    if result['phase'] in {'JOIN_FAILED','JOIN_BUSY'}:failures+=1;next_try=time.monotonic()+min(8,2**min(failures,3));command=None
   if command is None and time.monotonic()>=next_try:
    try:
     gate=getattr(self,'gate73',None)
     from .auth89 import check
     check(self,joining=True)
     if gate and hasattr(gate,'before_join'):gate.before_join()
    except AuthError as error:
     if controlled:raise
     notify(REASONS.get(str(error),REASONS['AUTH89_UNAVAILABLE']))
     if not ask(REASONS.get(str(error),REASONS['AUTH89_UNAVAILABLE'])+' Продолжать попытки после повторного входа или восстановления сети?'):
      self.command('CANCEL');notify('RECONNECT_CANCELLED');return False
     next_try=time.monotonic()+30;deadline=next_try+30
    except (ValueError,subprocess.SubprocessError):next_try=time.monotonic()+1;notify('Ждём подтверждения прежней версии сервера.' if getattr(self,'returning119',False) else 'Моды установлены. Ждём свежего разрешения сервера на подключение.')
    else:command=self.command('RETURN_JOIN' if getattr(self,'returning119',False) and self.config.get('return120') else 'JOIN')
   if time.monotonic()>=deadline:
    if controlled:raise ValueError('REMOTE70_JOIN_TIMEOUT')
    if not ask('Подключение занимает больше 30 секунд. Продолжать попытки?'):self.command('CANCEL');notify('RECONNECT_CANCELLED');return False
    deadline=time.monotonic()+30
   time.sleep(.1)
 def stop(self):
  if not self.job:return
  state=self.job.status()
  if not state['rootExited']:
   cmd=self.command('STOP')
   def observed():
    reply=self.status();return reply and reply['phase']=='STOP_REQUESTED' and all(reply[k]==cmd[k] for k in ('sequence','request')) and self.job.empty()
   self.stopping119=True
   try:self.wait(observed,30,'REMOTE70_CHILD_STOP',False)
   finally:self.stopping119=False
  else:
   self.stopping119=True
   try:self.wait(self.job.empty,15,'REMOTE70_CHILD_STOP',False)
   finally:self.stopping119=False
 def record_failure(self,error):
  self.release_report87()
  from .preflight87 import error_code
  code=error.args[0] if len(error.args)==1 and isinstance(error.args[0],str) else error_code(error) if isinstance(error,OSError) else ''
  self.failure_reason=REASONS.get(code,'Операция остановлена. Смотри безопасный отчёт и журнал клиента; исходный профиль не изменён.')
  stage=self.phase
  report=failure_data(error,{'phase':stage,'action':'run'})
  if isinstance(code,str) and re.fullmatch(r'[A-Z][A-Z0-9_]{1,80}',code):
   report['code']=code
  try:
   self.state('FAILED')
   json_write(self.root/'failure70.json' if self.root.exists() else self.folder/'failure70.json',report)
  except OSError:pass # Disk/ACL failure must not replace the safe original reason with raw paths/argv.
 def activate(self,notify,cancel,ask):
  try:self._activate(notify,cancel,ask)
  except InterruptedError as error:
   if not self.return_or_fail119(error,notify,cancel,ask):self.state('CANCELLED');notify('CANCELLED')
  except Exception as error:
   if self.return_or_fail119(error,notify,cancel,ask):return
   self.record_failure(error);raise PilotFailure(self.failure_reason+'\nОткрой папку отчётов этой установки.') from None
 def return_or_fail119(self,error,notify,cancel,ask,wait_lifetime=True):
  from .return119 import eligible,restore_menu
  if not eligible(self,error,cancel):return False
  try:restore_menu(self,error,notify,cancel,ask,wait_lifetime=wait_lifetime)
  except Exception as failed:
   self.record_failure(failed);raise PilotFailure(self.failure_reason+'\nОткрой папку отчётов этой установки.') from None
  return True
 @contextmanager
 def timed_update_step(self,label):
  started=time.monotonic()
  try:
   yield
  finally:
   try:print(f"MaRed update timing: {label} {time.monotonic()-started:.3f}s",flush=True)
   except OSError:pass

 def _activate(self,notify,cancel,ask):
  with self.timed_update_step('final-check'):
   self.state('ARMING');self.final_check()
  notify('COVER');self.state('ARMED')
  with self.timed_update_step('source-shutdown'):
   self.wait_action('COMMIT',30)
   self.wait(lambda:self.lease.closed(),120,'REMOTE70_SOURCE_EXIT',False)
   if not self.lease.normal():raise ValueError('REMOTE70_SOURCE_EXIT')
  if self.cancelled() or cancel():raise InterruptedError('REMOTE70_CANCELLED')
  with self.timed_update_step('verify-package'):
   if self.verify_remote()!=self.info:raise ValueError('REMOTE70_CANDIDATE')
  with self.timed_update_step('build-profile'):
   notify('PREPARING_GENERATION');self.build()
  with self.timed_update_step('start-client'):
   self.state('STARTING');notify('STARTING_UPDATED_CLIENT');self.start()
   self.wait(lambda:self.has_status('READY'),120,'REMOTE70_READY')
  if getattr(self,'gate73',None):
   with self.timed_update_step('server-admission'):
    self.gate73.installed(notify,cancel,ask)
  with self.timed_update_step('join'):
   joined=self.join(notify,cancel,ask)
  if joined:
   self.state('ACTIVE')
   self.discard_successful_snapshot_files()
   self.join_receipt_pending=bool(getattr(self,'gate73',None))
  else:self.state('CANCELLED')
  self.watch(notify,cancel,ask)
 def confirm_join_receipt(self):
  if getattr(self,'join_receipt_pending',False) and time.monotonic()>=getattr(self,'next_join_receipt',0):
   self.join_receipt_pending=self.gate73.joined() is False
   self.next_join_receipt=time.monotonic()+5
 def watch(self,notify,cancel,ask):
  while not self.job.status()['rootExited']:
   if cancel() or self.cancelled():self.stop();break
   if self.job.status()['logFailed']:raise ValueError('REMOTE70_CHILD_ERROR')
   self.confirm_join_receipt()
   time.sleep(.2)
  self.stop();self.state('COMPLETE')
 def run(self):
  cleaned=False
  def cleanup():
   nonlocal cleaned
   if not cleaned:
    cleaned=True
    self.cleanup()
  def activate_with_cleanup(notify,cancel,ask):
   try:self.activate(notify,cancel,ask)
   finally:cleanup()
  try:
   if os.name!='nt':raise ValueError('REMOTE70_WINDOWS')
   atomic(self.folder/'started70',self.id.encode(),new=True)
   self.prepare();self.wait_action('ARM');from .ui import run_cover
   run_cover(activate_with_cleanup,self.source,stop_message='Закрыть управляемую игру? Установщик завершит только запущенный им клиент. Сервер продолжит работу.')
  except InterruptedError:self.state('CANCELLED')
  except Exception as error:
   if not self.failure_reason:self.record_failure(error)
  finally:cleanup()
 def cleanup(self):
  try:
   self.release_report87();self.discard_staged_mods()
   if getattr(self,'gate73',None):self.gate73.abort()
  finally:
   try:
    if self.job:
     try:self.stop()
     except Exception:pass
     finally:self.job.close();self.job=None
   finally:
    try:
     if self.lease:self.lease.close()
    finally:
     if getattr(self,'apply_lease76',None):self.apply_lease76.close()
