#pragma once
#include <string>
#include <vector>

namespace psrift {
struct LaunchRequest { bool flatpak = true; std::string executable = "flatpak"; std::string nickname; std::string host; std::string profile; bool confirmed = false; };
struct LaunchCommand { std::string program; std::vector<std::string> arguments; std::string error; explicit operator bool() const { return error.empty(); } };
LaunchCommand buildLaunch(const LaunchRequest &request);
LaunchCommand buildSetup(const LaunchRequest &request);
std::vector<std::string> parseRegisteredNames(const std::string &output);
}
