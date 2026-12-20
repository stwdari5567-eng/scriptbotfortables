#include "engine.h"
#include <chrono>
#include <cstdlib>
#include <random>
#include <sstream>

std::vector<Step> Engine::parse(const std::string& text) {
    std::vector<Step> out;
    std::stringstream all(text);
    std::string item;
    while (std::getline(all, item, ';')) {
        std::stringstream ss(item);
        std::string a, b, c;
        if (!std::getline(ss, a, ',') || !std::getline(ss, b, ',') || !std::getline(ss, c, ',')) continue;
        try {
            Step s{std::stof(a), std::stof(b), std::stoi(c)};
            if (s.x < 0 || s.x > 1 || s.y < 0 || s.y > 1 || s.delayMs < 0) continue;
            out.push_back(s);
        } catch (...) {}
    }
    return out;
}

bool Engine::sleepMs(int ms) {
    std::unique_lock<std::mutex> lk(m_);
    return !cv_.wait_for(lk, std::chrono::milliseconds(ms), [this] { return stopFlag_.load(); });
}

bool Engine::start(std::vector<Step> steps, int cycles, TapFn tap) {
    if (running_.load() || steps.empty()) return false;
    stop();
    stopFlag_ = false;
    running_ = true;
    worker_ = std::thread([this, steps = std::move(steps), cycles, tap = std::move(tap)] {
        std::mt19937 rng(std::random_device{}());
        std::uniform_real_distribution<float> jitterPos(-0.004f, 0.004f);
        std::uniform_int_distribution<int> jitterMs(0, 250);
        for (int c = 0; (cycles <= 0 || c < cycles) && !stopFlag_; ++c) {
            for (const Step& s : steps) {
                if (stopFlag_) break;
                tap(s.x + jitterPos(rng), s.y + jitterPos(rng));
                if (!sleepMs(s.delayMs + jitterMs(rng))) break;
            }
        }
        running_ = false;
    });
    return true;
}

void Engine::stop() {
    {
        std::lock_guard<std::mutex> lk(m_);
        stopFlag_ = true;
    }
    cv_.notify_all();
    if (worker_.joinable()) worker_.join();
    running_ = false;
}
