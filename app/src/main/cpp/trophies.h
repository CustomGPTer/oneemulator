// Achievements, from RetroAchievements.org, for players who sign in. Built on their own open library (rcheevos, MIT).
#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace trophies {
/** The fingerprint a game file is known by there, or empty when it can't be worked out. From any thread, but not while a game is opening files on another. */
std::string hash(int console, const std::string& path);
/** Signs in and loads the game's list. (Drawing thread, with the game running.) */
void start(const std::string& user, const std::string& token, const std::string& hash, int console);
void stop();
/** After every frame of the game. */
void frame();
/** While the game's paused: answers are still dealt with. */
void idle();
/** The game went somewhere else: a saved moment, or the start. */
void jumped();
void restarted();
/** Earning is held while cheats are on. */
void hold(bool on);

// The app does the talking to the server: each request is "number, address, kind, body" on lines of their own.
std::string request();
void reply(int number, int status, const std::string& body);
/** Something to tell the player: "kind, id, title, words, points, picture" separated by tabs. Empty when there's nothing. */
std::string event();
/** Every achievement of this game: a line for the game, then a line each. */
std::string list();
}
