#pragma once
#include <atomic>
#include <condition_variable>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

struct Step {
    float x;      // 0..1 доля ширины экрана
    float y;      // 0..1 доля высоты экрана
    int delayMs;  // пауза ПОСЛЕ нажатия
};

// Ядро: хранит сценарий и крутит его в отдельном потоке.
class Engine {
public:
    using TapFn = std::function<void(float, float)>;
    ~Engine() { stop(); }

    // Формат: "x,y,delay_ms;x,y,delay_ms;..."
    static std::vector<Step> parse(const std::string& text);

    bool start(std::vector<Step> steps, int cycles, TapFn tap);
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
