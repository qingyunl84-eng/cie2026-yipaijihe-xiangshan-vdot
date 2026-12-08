#include <am.h>
#include <klib.h>
#include <stdint.h>

#define LOOP_N  256
#define SAMPLES 4
#define WARMUP  1

typedef unsigned long (*fn_t)(const int16_t *, const int16_t *, uint8_t *);

extern unsigned long bench_lat_vdot_e16        (const int16_t *, const int16_t *, uint8_t *);
extern unsigned long bench_lat_baseline_e16    (const int16_t *, const int16_t *, uint8_t *);
extern unsigned long bench_lat_move_e16        (const int16_t *, const int16_t *, uint8_t *);
extern unsigned long bench_lat_baseline_e16_mv (const int16_t *, const int16_t *, uint8_t *);
extern unsigned long bench_lat_vmul_e16        (const int16_t *, const int16_t *, uint8_t *);

enum { L_VDOT, L_BASE, L_MOVE, L_BASE_MV, L_VMUL, N_ITEM };

static const fn_t fns[N_ITEM] = {
  bench_lat_vdot_e16,
  bench_lat_baseline_e16,
  bench_lat_move_e16,
  bench_lat_baseline_e16_mv,
  bench_lat_vmul_e16,
};

static const int16_t a[8] __attribute__((aligned(16))) = { 100, 101, 102, 103, 104, 105, 106, 107 };
static const int16_t b[8] __attribute__((aligned(16))) = { 200, 201, 202, 203, 204, 205, 206, 207 };
static uint8_t out[16] __attribute__((aligned(16)));
static unsigned long best[N_ITEM];

static void p100(const char *label, long v) {
  if (v < 0) {
    v = -v;
    printf("  %s-%d.%02d\n", label, (int)(v / 100), (int)(v % 100));
  } else {
    printf("  %s%d.%02d\n", label, (int)(v / 100), (int)(v % 100));
  }
}

static long per_iter(int i) {
  return (long)(best[i] * 100 / LOOP_N);
}

int main(const char *args) {
  (void)args;
  printf("stage3 vdot e16 latency (RAW dependency chain)\n");
  printf("LOOP_N=%d  SAMPLES=%d\n\n", LOOP_N, SAMPLES);

  for (int i = 0; i < N_ITEM; i++) best[i] = ~0UL;

  for (int w = 0; w < WARMUP; w++)
    for (int i = 0; i < N_ITEM; i++) fns[i](a, b, out);

  for (int s = 0; s < SAMPLES; s++)
    for (int i = 0; i < N_ITEM; i++) {
      unsigned long c = fns[i](a, b, out);
      if (c < best[i]) best[i] = c;
    }

  long vdot = per_iter(L_VDOT);
  long base = per_iter(L_BASE);
  long vmul = per_iter(L_VMUL);
  long mv   = per_iter(L_MOVE) / 2;
  long bmv  = per_iter(L_BASE_MV);

  printf("latency (e16, cycles/iter)\n");
  p100("vdot_e16        ", vdot);
  p100("vmul_e16        ", vmul);
  p100("baseline_e16    ", base);
  p100("speedup_e16     ", vdot ? (base * 100 / vdot) : 0);
  printf("\n");

  printf("crosscheck (e16)\n");
  p100("move_e16        ", mv);
  p100("baseline_e16_mv ", bmv);
  p100("baseline_net    ", bmv - mv);
  printf("\ndone\n");
  return 0;
}
