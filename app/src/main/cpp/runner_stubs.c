#include <stdint.h>
#include <stddef.h>
#include <stdio.h>

struct GenesisSimInput;
struct GenesisWorker;

// 1. Replay & Runner
int genesis_replay_begin(struct GenesisSimInput *input) { (void)input; return 1; }
void genesis_replay_end(void) {}
int runner_load_state_file(const char *path) { (void)path; return 0; }
int runner_save_state_file(const char *path) { (void)path; return 0; }
int runner_write_screenshot_file(const char *path) { (void)path; return 0; }

// 2. Crash report & exe_relative
void crash_report_dump_persistent(void) {}
const char *exe_relative(const char *rel) { return rel; }

// 3. Runtime evidence
void runtime_evidence_init(void) {}
void runtime_evidence_tick(void) {}
void runtime_evidence_sync(void) {}
void runtime_evidence_add(const char *category, const char *evidence) { (void)category; (void)evidence; }
int  runtime_evidence_has(const char *category, const char *evidence) { (void)category; (void)evidence; return 0; }
size_t runtime_evidence_count(void) { return 0; }
void runtime_evidence_flush(void) {}

// 4. Genesis Engine Worker (Shadow jobs)
struct GenesisWorker* genesis_worker_create(void) { return NULL; }
void genesis_worker_start(struct GenesisWorker* w) { (void)w; }
void genesis_worker_join(struct GenesisWorker* w) { (void)w; }
void genesis_worker_destroy(struct GenesisWorker* w) { (void)w; }

// 5. Stubs SDL (sem SDL no Android)
void* SDL_CreateRenderer(void* win, int index, uint32_t flags) { (void)win; (void)index; (void)flags; return NULL; }
const char* SDL_GetHint(const char* name) { (void)name; return NULL; }
int SDL_ResetHint(const char* name) { (void)name; return 1; }
int SDL_SetHintWithPriority(const char* name, const char* value, int priority) { (void)name; (void)value; (void)priority; return 1; }
