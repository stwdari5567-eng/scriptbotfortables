#pragma once
#include <atomic>
#include <condition_variable>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

enum class StepType {
    Tap,
    Drag,
    Wait
};

struct Step {
    StepType type;
    float x;
    float y;
    float endX;
    float endY;
    int delayMs;
};

// Ядро: хранит сценарий и крутит его в отдельном потоке.
class Engine {
public:
    using StepFn = std::function<void(const Step&)>;
    ~Engine() { stop(); }

    // Форматы: "x,y,delay_ms;D,x1,y1,x2,y2,delay_ms;W,delay_ms;..."
    static std::vector<Step> parse(const std::string& text);

    bool start(std::vector<Step> steps, int cycles, StepFn performStep);
    void stop();
    bool running() const { return running_.load(); }

private:
    bool sleepMs(int ms);  // прерываемый сон, false если остановили
    std::thread worker_;
    std::atomic<bool> running_{false};
    std::atomic<bool> stopFlag_{false};
    std::mutex m_;
    std::condition_variable cv_;
};
