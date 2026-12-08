#!/bin/bash
# 05　选拔赛 e16 协同仿真与加速比复测
#
# 前置：已完成 01、02，并且已用 src/rtl/ 下的最终 RTL 与 NEMU e16 补丁重编 emu
# 用法：bash scripts/05-run-e16.sh
# 输出：e16 功能 8 组用例三方对照（预期 8/8 PASS）+ e16 RAW 依赖链加速比（预期 4.29x）
#
# 注意：与 04 不同，这里两个程序都可以开 --diff。
#       e16-perf 的依赖链不覆写 v3，difftest 不会误报，功能与性能一次跑完。

set -u

HERE=$(cd "$(dirname "$0")/.." && pwd)
: "${AM_HOME:?请先 export AM_HOME}"
: "${NOOP_HOME:?请先 export NOOP_HOME}"
: "${NEMU_HOME:?请先 export NEMU_HOME}"

REF="$NEMU_HOME/build/riscv64-nemu-interpreter-so"
WORK=/tmp/cie2026-e16
mkdir -p "$WORK"

echo "把 e16 测试程序放进 nexus-am……"
cp -r "$HERE/src/apps/stage3-vdot-e16-test" "$AM_HOME/apps/"
cp -r "$HERE/src/apps/stage3-vdot-e16-perf" "$AM_HOME/apps/"

echo "编译两个 e16 程序……"
for app in stage3-vdot-e16-test stage3-vdot-e16-perf; do
  rm -rf "$AM_HOME/apps/$app/build"
  make -C "$AM_HOME/apps/$app" ARCH=riscv64-xs CROSS_COMPILE=riscv64-linux-gnu- >/dev/null || exit 1
done

stage() {  # $1=app 目录名  $2=规范文件名
  local src
  src=$(ls "$AM_HOME/apps/$1"/build/*.bin 2>/dev/null | head -1)
  [ -z "$src" ] && { echo ""; return; }
  cp "$src" "$WORK/$2"
  echo "$WORK/$2"
}

T=$(stage stage3-vdot-e16-test e16-test.bin)
F=$(stage stage3-vdot-e16-perf e16-perf.bin)

run() {  # $1=标题  $2=镜像
  echo
  echo "================================================================"
  echo "  选拔赛 e16 复现    $1"
  echo "================================================================"
  [ -z "$2" ] && { echo "  二进制不存在，已跳过"; return; }
  cd "$NOOP_HOME" || return
  ./build/emu -i "$2" --diff="$REF" 2>&1 \
    | grep -aE "Difftest enabled|^case |^PASS|^FAIL|^vdot|^vmul|^baseline|^speedup|HIT GOOD TRAP|Core-0 instrCnt" \
    | sed -E -e $'s/\x1b\\[[0-9;]*[A-Za-z]//g' \
             -e 's/^\[PERF \]\[time=[^]]*\] SimTop\.[^:]*: //'
}

echo "开始，两轮合计约 2~4 分钟，中途无输出属正常。"
echo "参考模型：$REF"

run "第一轮   e16 功能与 64 位极值（8 个用例）" "$T"
run "第二轮   e16 RAW 依赖链加速比（256 轮）"   "$F"

echo
echo "================================================================"
echo "  两轮结束"
echo "================================================================"
