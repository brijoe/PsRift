#pragma once
#include <QObject>
#include <QProcess>
#include <QStringList>
#include <QTimer>
#include <QVariantMap>
#include <SDL.h>
#include "launchPolicy.h"

class Launcher final : public QObject {
  Q_OBJECT
  Q_PROPERTY(bool running READ running NOTIFY changed)
  Q_PROPERTY(QString status READ status NOTIFY changed)
  Q_PROPERTY(QStringList registeredNames READ registeredNames NOTIFY changed)
public:
  explicit Launcher(QObject *parent=nullptr);
  ~Launcher() override;
  bool running() const { return handedOff; }
  QString status() const { return statusCode; }
  QStringList registeredNames() const { return names; }
  Q_INVOKABLE void launch(bool flatpak,const QString &executable,const QString &nickname,const QString &host,const QString &profile,bool confirmed);
  Q_INVOKABLE void setup(bool flatpak,const QString &executable,const QString &profile);
  Q_INVOKABLE void refreshNames(bool flatpak,const QString &executable,const QString &profile);
  Q_INVOKABLE void savePreferences(bool flatpak,const QString &executable,const QString &nickname,const QString &host,const QString &profile,const QString &language);
  Q_INVOKABLE QVariantMap preferences() const;
  Q_INVOKABLE void backendReturned();
signals:
  void changed();
private:
  bool handedOff=false;
  QProcess listProcess;
  QString statusCode="idle";
  QStringList names;
  QByteArray listOutput;
  bool listFailed=false;
  quint64 listGeneration=0;
  QTimer pollTimer;
  SDL_GameController *controller=nullptr;
  int axisDirection=0;
  qint64 repeatAt=0;
  bool available(const psrift::LaunchRequest &request);
  void start(const psrift::LaunchCommand &command);
  void pollGamepad();
  void sendKey(int key);
};
