#include "launcher.h"
#include <QCoreApplication>
#include <QGuiApplication>
#include <QWindow>
#include <QKeyEvent>
#include <QSettings>
#include <QStandardPaths>
#include <QFileInfo>
#include <QDateTime>
#include <QVariantMap>
#include <QLocale>
#include <cstdlib>

static psrift::LaunchRequest request(bool flatpak,const QString &executable,const QString &profile) {
  psrift::LaunchRequest r;r.flatpak=flatpak;r.executable=executable.toStdString();r.profile=profile.toStdString();return r;
}
Launcher::Launcher(QObject *parent):QObject(parent){
  connect(&listProcess,&QProcess::readyReadStandardOutput,this,[this]{listOutput+=listProcess.readAllStandardOutput();if(listOutput.size()>65536){listFailed=true;listProcess.kill();listOutput.clear();}});
  connect(&listProcess,&QProcess::errorOccurred,this,[this](QProcess::ProcessError){listFailed=true;names.clear();statusCode="list-failed";emit changed();});
  connect(&listProcess,qOverload<int,QProcess::ExitStatus>(&QProcess::finished),this,[this](int exit,QProcess::ExitStatus status){
    listOutput+=listProcess.readAllStandardOutput();if(listOutput.size()>65536)listFailed=true;
    names.clear();if(!listFailed&&exit==0&&status==QProcess::NormalExit){for(const auto &n:psrift::parseRegisteredNames(listOutput.toStdString()))names.append(QString::fromStdString(n));statusCode=names.isEmpty()?"no-registrations":"names-ready";}else statusCode="list-failed";
    listOutput.clear();emit changed();
  });
  listProcess.setStandardErrorFile(QProcess::nullDevice());
  if(SDL_InitSubSystem(SDL_INIT_GAMECONTROLLER)==0){pollTimer.setInterval(16);connect(&pollTimer,&QTimer::timeout,this,&Launcher::pollGamepad);pollTimer.start();}
}
Launcher::~Launcher(){
  // Never terminate the streaming backend; it owns its session and safe disconnect UI.
  if(listProcess.state()!=QProcess::NotRunning){listFailed=true;listProcess.kill();listProcess.waitForFinished(500);}
  if(controller)SDL_GameControllerClose(controller);
  SDL_QuitSubSystem(SDL_INIT_GAMECONTROLLER);
}
bool Launcher::available(const psrift::LaunchRequest &r){
  if(running()){statusCode="already-running";emit changed();return false;}
  if(r.flatpak){
    if(QStandardPaths::findExecutable("flatpak").isEmpty()){statusCode="missing-backend";emit changed();return false;}
    QProcess check;check.start("flatpak",{"info","io.github.streetpea.Chiaki4deck"});
    if(!check.waitForFinished(2500)||check.exitStatus()!=QProcess::NormalExit||check.exitCode()!=0){if(check.state()!=QProcess::NotRunning){check.kill();check.waitForFinished(500);}statusCode="missing-backend";emit changed();return false;}
  }else if(!QFileInfo(QString::fromStdString(r.executable)).isExecutable()){statusCode="missing-backend";emit changed();return false;}
  return true;
}
void Launcher::start(const psrift::LaunchCommand &cmd){
  if(!cmd){statusCode=QString::fromStdString(cmd.error);emit changed();return;}
  QStringList args;for(const auto&a:cmd.arguments)args.append(QString::fromStdString(a));
  // QProcess argv only: never /bin/sh, no command string, no credential arguments.
  QProcess detached;
  detached.setProgram(QString::fromStdString(cmd.program));detached.setArguments(args);
  detached.setStandardOutputFile(QProcess::nullDevice());detached.setStandardErrorFile(QProcess::nullDevice());
  handedOff=detached.startDetached();statusCode=handedOff?"backend-open":"launch-failed";emit changed();
}
void Launcher::launch(bool f,const QString&e,const QString&n,const QString&h,const QString&p,bool confirmed){
  auto r=request(f,e,p);r.nickname=n.toStdString();r.host=h.toStdString();r.confirmed=confirmed;
  auto cmd=psrift::buildLaunch(r);if(!cmd){start(cmd);return;}if(available(r))start(cmd);
}
void Launcher::setup(bool f,const QString&e,const QString&p){auto r=request(f,e,p);auto cmd=psrift::buildSetup(r);if(!cmd){start(cmd);return;}if(available(r))start(cmd);}
void Launcher::refreshNames(bool f,const QString&e,const QString&p){
  auto r=request(f,e,p);auto cmd=psrift::buildSetup(r);if(!cmd){start(cmd);return;}if(!available(r)||listProcess.state()!=QProcess::NotRunning)return;
  QStringList args;for(const auto&a:cmd.arguments)args.append(QString::fromStdString(a));args.append("list");listFailed=false;names.clear();listOutput.clear();statusCode="listing";emit changed();const auto generation=++listGeneration;listProcess.start(QString::fromStdString(cmd.program),args);
  QTimer::singleShot(5000,&listProcess,[this,generation]{if(generation==listGeneration&&listProcess.state()!=QProcess::NotRunning){listFailed=true;listProcess.kill();statusCode="list-failed";emit changed();}});
}
void Launcher::backendReturned(){handedOff=false;statusCode="idle";emit changed();}
void Launcher::savePreferences(bool f,const QString&e,const QString&n,const QString&h,const QString&p,const QString&l){
  QSettings s;s.setValue("flatpak",f);s.setValue("executable",e);s.setValue("nickname",n);s.setValue("host",h);s.setValue("profile",p);s.setValue("language",l=="zh"?"zh":"en");
}
QVariantMap Launcher::preferences()const{QSettings s;return {{"flatpak",s.value("flatpak",true)},{"executable",s.value("executable","")},{"nickname",s.value("nickname","")},{"host",s.value("host","")},{"profile",s.value("profile","")},{"language",s.value("language",QLocale::system().language()==QLocale::Chinese?"zh":"en")}};}
void Launcher::sendKey(int key){if(auto*w=QGuiApplication::focusWindow()){QKeyEvent down(QEvent::KeyPress,key,Qt::NoModifier);QKeyEvent up(QEvent::KeyRelease,key,Qt::NoModifier);QCoreApplication::sendEvent(w,&down);QCoreApplication::sendEvent(w,&up);}}
void Launcher::pollGamepad(){
  SDL_Event e;
  while(SDL_PollEvent(&e)){
    if(e.type==SDL_CONTROLLERDEVICEADDED&&!controller)controller=SDL_GameControllerOpen(e.cdevice.which);
    if(e.type==SDL_CONTROLLERDEVICEREMOVED&&controller&&SDL_JoystickInstanceID(SDL_GameControllerGetJoystick(controller))==e.cdevice.which){SDL_GameControllerClose(controller);controller=nullptr;}
    if(!QGuiApplication::focusWindow())continue;
    if(e.type==SDL_CONTROLLERBUTTONDOWN){switch(e.cbutton.button){case SDL_CONTROLLER_BUTTON_A:sendKey(Qt::Key_Return);break;case SDL_CONTROLLER_BUTTON_B:sendKey(Qt::Key_Escape);break;case SDL_CONTROLLER_BUTTON_DPAD_UP:sendKey(Qt::Key_Up);break;case SDL_CONTROLLER_BUTTON_DPAD_DOWN:sendKey(Qt::Key_Down);break;case SDL_CONTROLLER_BUTTON_DPAD_LEFT:sendKey(Qt::Key_Left);break;case SDL_CONTROLLER_BUTTON_DPAD_RIGHT:sendKey(Qt::Key_Right);break;default:break;}}
  }
  if(!controller){for(int i=0;i<SDL_NumJoysticks();i++)if(SDL_IsGameController(i)){controller=SDL_GameControllerOpen(i);break;}}
  if(!controller||!QGuiApplication::focusWindow())return;
  int x=SDL_GameControllerGetAxis(controller,SDL_CONTROLLER_AXIS_LEFTX),y=SDL_GameControllerGetAxis(controller,SDL_CONTROLLER_AXIS_LEFTY);
  int direction=0;if(std::abs(x)>18000||std::abs(y)>18000)direction=std::abs(x)>std::abs(y)?(x<0?Qt::Key_Left:Qt::Key_Right):(y<0?Qt::Key_Up:Qt::Key_Down);
  auto now=QDateTime::currentMSecsSinceEpoch();if(direction&&(direction!=axisDirection||now>=repeatAt)){sendKey(direction);repeatAt=now+220;}axisDirection=direction;
}
