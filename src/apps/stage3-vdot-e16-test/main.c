#include <am.h>
#include <klib.h>
#include <stdint.h>

extern unsigned long run_vdot_e16(const int16_t *a, const int16_t *b, uint8_t *out);
extern unsigned long run_baseline_e16(const int16_t *a, const int16_t *b, uint8_t *out);

static int16_t a_buf[8] __attribute__((aligned(16)));
static int16_t b_buf[8] __attribute__((aligned(16)));
static uint8_t out_vdot[16] __attribute__((aligned(16)));
static uint8_t out_base[16] __attribute__((aligned(16)));

static uint64_t read_u64_le(const uint8_t *p) {
  uint64_t v = 0;
  for (int i = 0; i < 8; i++) {
    v |= ((uint64_t)p[i]) << (8 * i);
  }
  return v;
}

static int check_case(const char *name, int16_t va, int16_t vb, int mode, int64_t expected) {
  for (int i = 0; i < 8; i++) {
    if (mode == 1) {
      // 递增序列
      a_buf[i] = (int16_t)(va + i);
      b_buf[i] = (int16_t)(vb + i);
    } else if (mode == 2) {
      // 正负交替抵消
      a_buf[i] = (i & 1) ? (int16_t)(-va) : va;
      b_buf[i] = vb;
    } else {
      a_buf[i] = va;
      b_buf[i] = vb;
    }
  }

  int64_t ref = 0;
  for (int i = 0; i < 8; i++) {
    ref += (int64_t)a_buf[i] * (int64_t)b_buf[i];
  }
  if (ref != expected) {
    printf("FAIL [%s]: scalar ref mismatch\n", name);
    return 1;
  }

  for (int i = 0; i < 16; i++) {
    out_vdot[i] = 0xa5;
    out_base[i] = 0x5a;
  }

  unsigned long vl1 = run_vdot_e16(a_buf, b_buf, out_vdot);
  unsigned long vl2 = run_baseline_e16(a_buf, b_buf, out_base);
  if (vl1 != 8 || vl2 != 8) {
    printf("FAIL [%s]: vl mismatch (%d, %d)\n", name, (int)vl1, (int)vl2);
    return 1;
  }

  uint64_t got_vdot = read_u64_le(out_vdot);
  uint64_t got_base = read_u64_le(out_base);
  if (got_vdot != (uint64_t)expected || got_base != (uint64_t)expected) {
    printf("FAIL [%s]: vdot=0x%08x%08x base=0x%08x%08x exp=0x%08x%08x\n",
           name,
           (uint32_t)(got_vdot >> 32), (uint32_t)got_vdot,
           (uint32_t)(got_base >> 32), (uint32_t)got_base,
           (uint32_t)((uint64_t)expected >> 32), (uint32_t)expected);
    return 1;
  }

  // 检查高 64 位（字节 8..15）全为零
  for (int i = 8; i < 16; i++) {
    if (out_vdot[i] != 0 || out_base[i] != 0) {
      printf("FAIL [%s]: upper byte %d non-zero (vdot=%d base=%d)\n",
             name, i, (int)out_vdot[i], (int)out_base[i]);
      return 1;
    }
  }

  printf("PASS [%s]: 0x%08x%08x (vdot == baseline == ref, upper64=0)\n",
         name, (uint32_t)(got_vdot >> 32), (uint32_t)got_vdot);
  return 0;
}

int main(const char *args) {
  (void)args;
  printf("stage3 vdot e16 functional & baseline test start\n");

  if (check_case("positive",   100,    200,    1, 168540LL)) return 1;
  if (check_case("negative",  -100,    200,    1, -157060LL)) return 1;
  if (check_case("zero",         0,      0,    0, 0LL)) return 1;
  if (check_case("cancel",   32767,  32767,    2, 0LL)) return 1;
  // 下面 3 组结果绝对值均超过 32 位有符号上限（2^31-1），专门验证 64 位无溢出！
  if (check_case("max-max",  32767,  32767,    0, 8589410312LL)) return 1;
  if (check_case("min-min", -32768, -32768,    0, 8589934592LL)) return 1;
  if (check_case("min-max", -32768,  32767,    0, -8589672448LL)) return 1;
  if (check_case("max-min",  32767, -32768,    0, -8589672448LL)) return 1;

  printf("PASS: stage3 vdot e16 all 8 cases (vdot & baseline & upper64 zero)\n");
  return 0;
}
