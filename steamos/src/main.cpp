#include <QGuiApplication>
#include <QQmlApplicationEngine>
#include <QQmlContext>
#include <QTimer>
#include <QDebug>
#include "launcher.h"
int main(int argc,char **argv){
  QGuiApplication app(argc,argv);
  app.setOrganizationName("PsRift");app.setApplicationName("PsRiftSteamOS");app.setApplicationDisplayName("PsRift · SteamOS launcher preview");
  Launcher launcher;QQmlApplicationEngine engine;
  engine.rootContext()->setContextProperty("launcher",&launcher);
  engine.load(QUrl("qrc:/ui/qml/Main.qml"));
  if(engine.rootObjects().isEmpty())return 1;
  if(app.arguments().contains("--smoke-test")){
    QTimer::singleShot(800, &app, [&](){ qInfo() << "PsRift QML loaded successfully"; app.exit(0); });
  }
  return app.exec();
}
