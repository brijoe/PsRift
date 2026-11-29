// SPDX-License-Identifier: AGPL-3.0-only
#include "launcher.h"
#include <QGuiApplication>
#include <QCoreApplication>
#include <QElapsedTimer>
#include <QThread>
#include <QEventLoop>
#include <QFileInfo>
#include <cstdio>
#include <cstdlib>

static int checks=0;
static void check(bool value,const char*label){++checks;if(!value){std::fprintf(stderr,"FAIL: %s\n",label);std::exit(1);}}
static bool waitFor(Launcher &launcher,int milliseconds){
  QElapsedTimer elapsed;elapsed.start();
  while(elapsed.elapsed()<milliseconds){
    QCoreApplication::processEvents(QEventLoop::AllEvents,20);
    if(launcher.status()!="listing")return true;
    QThread::msleep(2);
  }
  return false;
}
int main(int argc,char**argv){
  // This executable doubles as a bounded fake registration-list backend.
  // It never launches a real streamer or touches console credentials.
  if(argc>1){
    QString mode=qEnvironmentVariable("PSRIFT_FAKE_LIST_MODE");
    if(mode=="slow"){QThread::msleep(10000);return 0;}
    if(mode=="fail"){std::puts("Host: MustNotAppear");return 7;}
    if(mode=="large"){for(int i=0;i<70000;i++)std::putchar('x');std::puts("\nHost: MustNotAppear");return 0;}
    if(argc!=4||QString::fromUtf8(argv[1])!="--profile"||QString::fromUtf8(argv[2])!="profile with spaces;literal"||QString::fromUtf8(argv[3])!="list")return 9;
    std::puts("Host: First console ");std::puts("Host: Second console ");std::puts("Host: First console ");return 0;
  }
  QGuiApplication app(argc,argv);
  QString executable=QCoreApplication::applicationFilePath();
  {
    Launcher launcher;
    qputenv("PSRIFT_FAKE_LIST_MODE","ok");
    launcher.refreshNames(false,executable,"profile with spaces;literal");
    check(launcher.status()=="listing","explicit listing state");
    check(waitFor(launcher,3000),"successful list completes");
    check(launcher.status()=="names-ready","successful list status");
    check(launcher.registeredNames()==QStringList({"First console","Second console"}),"argv literal, names parsed and deduplicated");
    qputenv("PSRIFT_FAKE_LIST_MODE","fail");launcher.refreshNames(false,executable,"");
    check(launcher.registeredNames().isEmpty(),"old names cleared at new attempt");
    check(waitFor(launcher,3000)&&launcher.status()=="list-failed","nonzero list rejected");
    check(launcher.registeredNames().isEmpty(),"failed stdout not treated as registrations");
    qputenv("PSRIFT_FAKE_LIST_MODE","large");launcher.refreshNames(false,executable,"");
    check(waitFor(launcher,3000)&&launcher.status()=="list-failed","over-limit output fails closed");
    check(launcher.registeredNames().isEmpty(),"oversized output names rejected");
    qputenv("PSRIFT_FAKE_LIST_MODE","slow");launcher.refreshNames(false,executable,"");
    check(waitFor(launcher,6500)&&launcher.status()=="list-failed","enumeration timeout");
    // Drain the killed enumeration before starting the next test.
    QElapsedTimer drain;drain.start();while(drain.elapsed()<100){QCoreApplication::processEvents();QThread::msleep(2);}
    qputenv("PSRIFT_FAKE_LIST_MODE","ok");launcher.refreshNames(false,executable,"profile with spaces;literal");
    check(waitFor(launcher,3000)&&launcher.status()=="names-ready","recovery after failure");
    check(!launcher.running(),"enumeration never claims live stream");
  }
  qputenv("PSRIFT_FAKE_LIST_MODE","slow");
  QElapsedTimer elapsed;elapsed.start();
  {Launcher launcher;launcher.refreshNames(false,executable,"");}
  check(elapsed.elapsed()<2000,"destructor reaps enumeration without waiting full backend sleep");
  qunsetenv("PSRIFT_FAKE_LIST_MODE");
  std::printf("PASS: %d native process-handoff checks. Fake backend only, no SteamOS hardware or stream.\n",checks);
  return 0;
}
