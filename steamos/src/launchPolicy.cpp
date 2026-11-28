#include "launchPolicy.h"
#include <algorithm>
#include <cctype>
#include <sstream>

namespace psrift {
static bool safeText(const std::string &text, size_t limit) {
  return !text.empty() && text.size() <= limit && text.front() != '-' &&
    std::none_of(text.begin(), text.end(), [](unsigned char c) { return c < 32 || c == 127; });
}
static bool validHost(const std::string &host) {
  return safeText(host,253) && std::all_of(host.begin(),host.end(),[](unsigned char c){
    return std::isalnum(c) || c == '.' || c == '-' || c == ':';
  });
}
static LaunchCommand base(const LaunchRequest &r) {
  if (!r.flatpak && (r.executable.empty() || r.executable.front() != '/' || !safeText(r.executable,4096)))
    return {{},{},"invalid-executable"};
  LaunchCommand cmd{r.flatpak ? "flatpak" : r.executable,{}, {}};
  if(r.flatpak)cmd.arguments={"run","io.github.streetpea.Chiaki4deck"};
  if(!r.profile.empty()){
    if(!safeText(r.profile,128))return {{},{},"invalid-profile"};
    cmd.arguments.push_back("--profile");cmd.arguments.push_back(r.profile);
  }
  return cmd;
}
LaunchCommand buildSetup(const LaunchRequest &r) { return base(r); }
LaunchCommand buildLaunch(const LaunchRequest &r) {
  if(!r.confirmed)return {{},{},"confirmation-required"};
  if(!safeText(r.nickname,256))return {{},{},"invalid-nickname"};
  if(!validHost(r.host))return {{},{},"invalid-host"};
  auto cmd=base(r);if(!cmd)return cmd;
  // Qt's upstream parser treats all arguments after "stream" as positional.
  cmd.arguments.insert(cmd.arguments.end(),{"--fullscreen","--exit-app-on-stream-exit","stream",r.nickname,r.host});
  return cmd;
}
std::vector<std::string> parseRegisteredNames(const std::string &output) {
  std::istringstream in(output);std::string line;std::vector<std::string> names;
  while(std::getline(in,line)){
    if(line.rfind("Host: ",0)!=0)continue;
    auto name=line.substr(6);while(!name.empty()&&name.back()==' ')name.pop_back();
    if(safeText(name,256)&&std::find(names.begin(),names.end(),name)==names.end())names.push_back(name);
  }
  return names;
}
}
