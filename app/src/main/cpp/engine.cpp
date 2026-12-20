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
        std::string action, a, b, c, d, e;
        if (!std::getline(ss, action, ',')) continue;
        try {
            Step step{};
            if (action == "W") {
                if (!std::getline(ss, a, ',')) continue;
                step = {StepType::Wait, 0, 0, 0, 0, std::stoi(a)};
            } else if (action == "D") {
                if (!std::getline(ss, a, ',') || !std::getline(ss, b, ',')
                        || !std::getline(ss, c, ',') || !std::getline(ss, d, ',')
                        || !std::getline(ss, e, ',')) continue;
                step = {StepType::Drag, std::stof(a), std::stof(b), std::stof(c),
                        std::stof(d), std::stoi(e)};
            } else {
                if (!std::getline(ss, a, ',') || !std::getline(ss, b, ',')) continue;
                step = {StepType::Tap, std::stof(action), std::stof(a), 0, 0, std::stoi(b)};
            }
            if (step.delayMs < 0) continue;
            if (step.type != StepType::Wait
                    && (step.x < 0 || step.x > 1 || step.y < 0 || step.y > 1)) continue;
            if (step.type == StepType::Drag
                    && (step.endX < 0 || step.endX > 1 || step.endY < 0 || step.endY > 1)) continue;
            out.push_back(step);
        } catch (...) {}
    }
    return out;
}

bool Engine::sleepMs(int ms) {
    std::unique_lock<std::mutex> lk(m_);
    return !cv_.wait_for(lk, std::chrono::milliseconds(ms), [this] { return stopFlag_.load(); });
}

bool Engine::start(std::vector<Step> steps, int cycles, StepFn performStep) {
    if (running_.load() || steps.empty()) return false;
    stop();
    stopFlag_ = false;
    running_ = true;
    worker_ = std::thread([this, steps = std::move(steps), cycles,
                           performStep = std::move(performStep)] {
        std::mt19937 rng(std::random_device{}());
        std::uniform_real_distribution<float> jitterPos(-0.004f, 0.004f);
        std::uniform_int_distribution<int> jitterMs(0, 250);
        for (int c = 0; (cycles <= 0 || c < cycles) && !stopFlag_; ++c) {
            for (const Step& s : steps) {
                if (stopFlag_) break;
                if (s.type == StepType::Tap) {
                    Step jittered = s;
                    jittered.x += jitterPos(rng);
                    jittered.y += jitterPos(rng);
                    performStep(jittered);
                } else if (s.type == StepType::Drag) {
                    Step jittered = s;
                    jittered.x += jitterPos(rng);
                    jittered.y += jitterPos(rng);
                    jittered.endX += jitterPos(rng);
                    jittered.endY += jitterPos(rng);
                    performStep(jittered);
                }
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
