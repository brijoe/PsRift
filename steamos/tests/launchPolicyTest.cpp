#include "launchPolicy.h"
#include <cstdlib>
#include <iostream>
static int checks=0;
static void require(bool ok,const char *label){++checks;if(!ok){std::cerr<<label<<'\n';std::exit(1);}}
int main(){
  psrift::LaunchRequest r;r.nickname="Living room PS5";r.host="192.0.2.5";
  require(!psrift::buildLaunch(r),"confirmation required");r.confirmed=true;
  auto c=psrift::buildLaunch(r);require(bool(c),"valid flatpak request");
  require(c.program=="flatpak","flatpak executable");
  require(c.arguments==std::vector<std::string>({"run","io.github.streetpea.Chiaki4deck","--fullscreen","--exit-app-on-stream-exit","stream","Living room PS5","192.0.2.5"}),"verified CLI order");
  r.profile="Handheld";c=psrift::buildLaunch(r);require(c.arguments[2]=="--profile"&&c.arguments[3]=="Handheld","profile before positional command");
  r.nickname="PS5; touch /tmp/not-executed";c=psrift::buildLaunch(r);require(bool(c)&&c.arguments[c.arguments.size()-2]==r.nickname,"nickname is one argv; no shell expansion");
  r.nickname="--passcode";require(!psrift::buildLaunch(r),"option-like nickname rejected");
  r.nickname="PS5";r.host="192.0.2.5;echo test";require(!psrift::buildLaunch(r),"host shell syntax rejected");
  r.host="example.org/path";require(!psrift::buildLaunch(r),"not a hostname");
  r.host="2001:db8::5";require(bool(psrift::buildLaunch(r)),"bare ipv6 accepted as argument");
  r.flatpak=false;r.executable="chiaki-ng";require(!psrift::buildLaunch(r),"native path must be explicit");
  r.executable="/opt/Chiaki App/chiaki";c=psrift::buildLaunch(r);require(bool(c)&&c.program==r.executable,"space in executable never shell split");
  r.profile="bad\nprofile";require(!psrift::buildLaunch(r),"control characters rejected");
  r.profile="";auto setup=psrift::buildSetup(r);require(bool(setup)&&setup.arguments.empty(),"setup opens backend GUI without stream flags");
  auto names=psrift::parseRegisteredNames("noise\nHost: Living room PS5 \nHost: Living room PS5 \nHost: Office\n");
  require(names==std::vector<std::string>({"Living room PS5","Office"}),"upstream list parsing");
  std::cout<<"launchPolicyTest: "<<checks<<" checks passed\n";
}
