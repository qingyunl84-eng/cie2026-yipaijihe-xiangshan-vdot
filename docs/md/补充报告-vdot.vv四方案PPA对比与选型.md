# vdot.vv 四方案 PPA 对比与选型

> CIE 香山赛道补充报告  A～D 源码、比较条件与后端证据

团队：一拍即合

## 阅读目录

- **[第 1 章  四种方案与计算约定](#第-1-章-四种方案与计算约定)**
  - [1.1  方案总览](#11-方案总览)
  - [1.2  e8、e16 的输入与输出](#12-e8e16-的输入与输出)
- **[第 2 章  共用的乘法数据通路](#第-2-章-共用的乘法数据通路)**
  - [2.1  从源分块到完整乘积](#21-从源分块到完整乘积)
  - [2.2  第 i 项乘积怎样选块和切位](#22-第-i-项乘积怎样选块和切位)
- **[第 3 章  分立归约方案 A、B](#第-3-章-分立归约方案-ab)**
  - [3.1  A 方案的二叉加法树](#31-a-方案的二叉加法树)
  - [3.2  B 方案的 CSA 压缩树](#32-b-方案的-csa-压缩树)
- **[第 4 章  共享归约方案 C、D](#第-4-章-共享归约方案-cd)**
  - [4.1  树前选乘积与输出格式](#41-树前选乘积与输出格式)
  - [4.2  C 走二叉树，D 走 CSA](#42-c-走二叉树d-走-csa)
- **[第 5 章  接线与逐拍核对](#第-5-章-接线与逐拍核对)**
  - [5.1  VIMacU 与独立原型的接入位置](#51-vimacu-与独立原型的接入位置)
  - [5.2  用 C128 追踪乘积切片和模式](#52-用-c128-追踪乘积切片和模式)
- **[第 6 章  源码索引与评估范围](#第-6-章-源码索引与评估范围)**
  - [6.1  四方案在评估 RTL 中的对应位置](#61-四方案在评估-rtl-中的对应位置)
  - [6.2  物理评估与整核证据的对应](#62-物理评估与整核证据的对应)
- **[第 7 章  DC 综合与布局布线结果](#第-7-章-dc-综合与布局布线结果)**
  - [7.1  约束、工艺与综合结果](#71-约束工艺与综合结果)
  - [7.2  布线后面积、时序与功耗](#72-布线后面积时序与功耗)
  - [7.3  综合与布线结果的差异](#73-综合与布线结果的差异)
  - [7.4  原始证据与版图](#74-原始证据与版图)
  - [7.5  最终方案选择](#75-最终方案选择)
- **[第 8 章  交付批次、原始记录与结论](#第-8-章-交付批次原始记录与结论)**
  - [8.1  标准批次与历史批次分开登记](#81-标准批次与历史批次分开登记)
  - [8.2  从报告追到结论](#82-从报告追到结论)
  - [8.3  取舍与尚未证实的事项](#83-取舍与尚未证实的事项)
- **[附录 A  早期 Vivado 单元级时序记录](#附录-a-早期-vivado-单元级时序记录)**
  - [A.1  历史配置与适用范围](#a1-历史配置与适用范围)
  - [A.2  原报告的时序汇总](#a2-原报告的时序汇总)
  - [A.3  原报告的最差路径](#a3-原报告的最差路径)

# 第 1 章  四种方案与计算约定

最终选择 A（分立二叉树）。本报告保留 A～D 的完整实现与位宽说明，再列出同批 DC 和 Innovus 的面积、时序、功耗与版图。候选结构共同复用 VIMac64b，差别在完整乘积之后的归约方式和精度选择；这些差别必须结合映射与布线数据评价。

## 1.1  方案总览

**表 1  A～D 的归约结构**

| 方案 | 精度选择位置 | 归约硬件 | 结果整理 |
| --- | --- | --- | --- |
| A  分立二叉树 | 两棵树求和之后 | e8、e16 各一棵二叉加法树 | 各自形成完整结果，出口选一路 |
| B  分立 CSA | 两棵树求和之后 | e8、e16 各一棵 CSA 压缩树 | 各自完成末级加法，出口选一路 |
| C  共享二叉树 | 逐项选择乘积后进树 | 一棵 32 位输入的二叉加法树 | 共用总和，按模式保留低 32 或 64 位 |
| D  共享 CSA | 逐项选择乘积后进树 | 一棵 32 位输入的 CSA 压缩树 | 共用总和，按模式保留低 32 或 64 位 |

## 1.2  e8、e16 的输入与输出

VLEN 在生成电路时选定为 128 或 256。每个生成版本都保留运行时的 e8、e16 模式选择。每次从零开始求和，参与计算的乘积数固定为 VLEN/16。e8 使用两路源向量各自的低半部，e16 使用整个源向量。两种模式的源元素都按有符号补码解释。

**表 2  每种配置使用的乘积与结果字段**

| VLEN | 模式 | 点积项数 | 取用每路源的位段 | 目的向量有效字段 |
| --- | --- | --- | --- | --- |
| 128 | e8 | 8 | [63:0] | vd[31:0] |
| 128 | e16 | 8 | [127:0] | vd[63:0] |
| 256 | e8 | 16 | [127:0] | vd[31:0] |
| 256 | e16 | 16 | [255:0] | vd[63:0] |

低 32 位或低 64 位保存带符号的总和，目的向量的其余位写零。例如总和为 −20 时，e8 的低 64 位为 0x00000000FFFFFFEC，e16 的低 64 位为 0xFFFFFFFFFFFFFFEC。

# 第 2 章  共用的乘法数据通路

## 2.1  从源分块到完整乘积

每个 VIMac64b 接收两路源各 64 位，输出一根 128 位 fullProducts 总线。VLEN=128 用两个块，VLEN=256 用四个块。e8 时每块产出八个 16 位乘积，e16 时每块产出四个 32 位乘积。乘法块内部先压缩部分积，再生成最终乘积。fullProducts 直接连到已寄存的 walOut_r，因此归约读取的是截取普通乘法结果之前的完整乘积。

**表 3  乘法、归约和结果寄存的边界**

| 位置 | 独立评估顶层中的信号或模块 | 每一步处理的数据 |
| --- | --- | --- |
| 输入寄存器 | a_q、b_q、e16_q | 保存整条源向量和乘法精度 |
| 维持原乘法流水 | VIMac64b，wallaceOut_mid_reg_0、walOut_r | 先寄存压缩结果，再寄存完整乘积 |
| 归约及格式化 | io_fullProducts → 取项、求和、结果拼接 | 按 A～D 的方案完成组合逻辑 |
| 输出寄存器 | io_result_REG → io_result | 输出低位点积，向量其余位清零 |

## 2.2  第 i 项乘积怎样选块和切位

先用 64/SEW 算出每块的元素数。整数除法得到块号，取模得到块内编号。每项乘积占 2×SEW 位，用块内编号乘以这个位宽就得到切片起始位。asSInt 保留切出的位模式，并让后续加法按补码计算。

> *源码 1  C、D 目录 VdotReductionTrees.scala 第 39–45 行*

```
  39    private def productAt(blocks: Seq[UInt], i: Int, sew: Int): SInt = {
  40      val perBlock = 64 / sew
  41      val productBits = 2 * sew
  42      val block = blocks(i / perBlock)
  43      val low = (i % perBlock) * productBits
  44      block(low + productBits - 1, low).asSInt
  45    }
```

以第 4 项为例（从 0 开始编号），e8 的每块有 8 项，从块 0 取 [79:64]。e16 的每块有 4 项，从块 1 取 [31:0]。两种取法对应同一个点积下标。VLEN=256 时，e8 使用块 0 和块 1，e16 使用全部四块。

# 第 3 章  分立归约方案 A、B

## 3.1  A 方案的二叉加法树

A 分别以 16 位和 32 位的乘积建两棵树。每层两项一组，使用有符号 +&，和比输入多一位。VLEN=128 时项数由 8 减至 4、2、1，e8 和 e16 的总和分别为 19 位和 35 位。VLEN=256 时多一层，分别为 20 位和 36 位。各自的总和先在 SInt 上扩到 32 或 64 位，转为 UInt 后再为向量高位补零。

> *源码 2  A_分立二叉树/VdotReduction.scala 第 17–24、27–36 行*

```
  17      val products = Vector.tabulate(elements) { i =>
  18        val block = blocks(i / elementsPerBlock)
  19        val low = (i % elementsPerBlock) * productBits
  20        block(low + productBits - 1, low).asSInt
  21      }
  22      val dotSum = reduceLevel(products, 1)
  23      // 先符号扩展到结果字段，再以零填充目的寄存器其余位。
  24      dotSum.pad(resultBits).asUInt.pad(destBits)
  27    private def reduceLevel(terms: Vector[SInt], level: Int): SInt = {
  28      if (terms.size == 1) terms.head
  29      else {
  30        val next = terms.grouped(2).zipWithIndex.map { case (pair, index) =>
  31          if (pair.size == 1) pair.head
  32          else (pair.head +& pair(1)).suggestName(s"dotSumL${level}_${index}")
  33        }.toVector
  34        reduceLevel(next, level + 1)
  35      }
  36    }
```

外层先计算 dotE8Result 和 dotE16Result，由输出阶段的模式选择完整的结果向量。树的递归在生成电路时展开，各层加法在寄存器之间逐级传播。

## 3.2  B 方案的 CSA 压缩树

B 保留 A 的两棵独立归约树与树后选择。每棵树先把输入按对应精度扩到求和位宽，再将三个同宽位串压成两个。异或给出和位，多数函数给出进位，进位左移一位后送入下一层。同一列的进位在压缩阶段不会一路传到最高位。压到两项时，最后一次加法才传播进位。

> *源码 3  B_分立CSA/VdotReduction.scala 第 13–15、24–27、30–46 行*

```
  13      val productBits = 2 * sew
  14      val sumWidth = productBits + log2Ceil(elements)
  15      require(resultBits >= sumWidth, "result field would truncate the sum")
  24      val rows = products.map(_.pad(sumWidth).asUInt)
  25      val dotSum = reduceCsa(rows, sumWidth, level = 1).asSInt
  26      // 先符号扩展到结果字段，再以零填充目的寄存器其余位。
  27      dotSum.pad(resultBits).asUInt.pad(destBits)
  30    private def reduceCsa(rows: Vector[UInt], width: Int, level: Int): UInt = {
  31      rows.size match {
  32        case 1 => rows.head
  33        case 2 => (rows(0) +% rows(1)).suggestName("dotCsaFinal")
  34        case _ =>
  35          val next = rows.grouped(3).zipWithIndex.flatMap {
  36            case (Vector(a, b, c), index) =>
  37              val sum = a ^ b ^ c
  38              val majority = (a & b) | (a & c) | (b & c)
  39              val carry = (majority << 1)(width - 1, 0)
  40              sum.suggestName(s"dotCsaL${level}_${index}_sum")
  41              carry.suggestName(s"dotCsaL${level}_${index}_carry")
  42              Vector(sum, carry)
  43            case (tail, _) => tail // 这一层剩下的一项或两项直接送下一层。
  44          }.toVector
  45          reduceCsa(next, width, level + 1)
  46      }
```

sumWidth 等于乘积位宽加上 ⌈log₂(点积项数)⌉。压缩中每行都保持该位宽，按模 2^sumWidth 计算，末端用 asSInt 重新解释补码。该位宽容得下真实的有符号总和，因此最后得到的正负值仍与两两相加相同。

# 第 4 章  共享归约方案 C、D

## 4.1  树前选乘积与输出格式

C 和 D 都在归约之前为每个下标选择乘积。e8 的 16 位乘积先做符号扩展，与 32 位 e16 乘积接到同一个 Mux。这样 e8 和 e16 共用一棵 32 位输入的树。第 2.2 节举例的第 4 项，在 C128 的 SystemVerilog 中对应 dotResult_selected_4。

> *源码 4  C、D 目录 VdotReductionTrees.scala 第 9–19 行*

```
   9      val elements = elementCount(blocks, vlen)
  10      val selected = Vector.tabulate(elements) { i =>
  11        val p8 = productAt(blocks, i, sew = 8)
  12        val p16 = productAt(blocks, i, sew = 16)
  13        Mux(outIsE16, p16, p8.pad(32)) // 两个输入都是 32 位 SInt。
  14      }

  16      val sum = reduce(selected, useCsa) // 每个硬件版本只在此构建一次归约树。
  17      val word = sum.pad(64).asUInt
  18      val high32 = Mux(outIsE16, word(63, 32), 0.U(32.W))
  19      Cat(high32, word(31, 0)).pad(vlen)
```

树后先把总和按有符号数扩成 64 位。e16 保留全部 64 位，e8 只保留低 32 位，并将 [63:32] 置零。随后以无符号位串补齐到 VLEN。这一级的模式选择只整理输出字段，求和已经完成。

## 4.2  C 走二叉树，D 走 CSA

C 调用 shared 时令 useCsa=false，选中的乘积走 reduceLevel。D 传 true，先把各项扩到总和位宽，再送入 reduceCsa。useCsa 是 Scala 生成参数，决定一份电路里生成哪种树。outIsE16 是硬件信号，运行时决定树输入取哪种精度。

> *源码 5  D_共享CSA/VdotReductionTrees.scala 第 47–55 行*

```
  47    private def reduce(terms: Vector[SInt], useCsa: Boolean): SInt = {
  48      if (useCsa) {
  49        val width = terms.head.getWidth + log2Ceil(terms.size)
  50        val rows = terms.map(_.pad(width).asUInt)
  51        reduceCsa(rows, width, level = 1).asSInt
  52      } else {
  53        reduceLevel(terms, level = 1)
  54      }
  55    }
```

共享能省去一套独立的归约，但 e8 也要经过 32 位输入的树，树前另有逐项 Mux。比较 A 和 C 或 B 和 D 时，面积与路径延迟同时受这些变化影响。第 6 章列出了能定位这两处变化的评估文件。

# 第 5 章  接线与逐拍核对

## 5.1  VIMacU 与独立原型的接入位置

整核接线位置在 XiangShan/src/main/scala/xiangshan/backend/fu/wrapper/VIMacU.scala 的 dotResult 归约段。A、B 的调用相同，各取本方案的 VdotReduction.scala。C、D 使用 VdotReductionTrees.scala，在 shared 调用中分别传 false 和 true。四版都从 vimacs.map(_.io.fullProducts) 取数，用 outVecCtrl.vsew 选择与乘积同拍的模式。

> *源码 6  A、B 目录 VIMacU 替换片段 第 1–10 行*

```
   1  private val dotElements = dataWidth / 16
   2  private val dotBlocks = vimacs.map(_.io.fullProducts)
   3  private val dotE8Result = VdotReduction(
   4    dotBlocks, 8, dotElements, 32, dataWidth
   5  )
   6  private val dotE16Result = VdotReduction(
   7    dotBlocks, 16, dotElements, 64, dataWidth
   8  )
   9  private val dotIsE16 = outVecCtrl.vsew === VSew.e16
  10  private val dotResult = Mux(dotIsE16, dotE16Result, dotE8Result)
```

> *源码 7  C_共享二叉树/VIMacU 替换片段 第 1–6 行*

```
   1  private val dotElements = dataWidth / 16
   2  private val dotBlocks = vimacs.map(_.io.fullProducts)
   3  private val dotIsE16 = outVecCtrl.vsew === VSew.e16
   4  private val dotResult = VdotReductionTrees.shared(
   5    dotBlocks, dotIsE16, dataWidth, useCsa = false
   6  )
```

独立 Chisel 原型在 prototype/VdotPrototype.scala 的 io.result 赋值处替换归约调用。两类调用都使用已有的 blocks 与 modeS2。四份 VIMacU 接线片段对应各自方案，完整归约源码放在同一个 wrapper 包下。

## 5.2  用 C128 追踪乘积切片和模式

在独立评估 RTL 里，VIMac64b 的 wallaceOut_mid_reg_0 和 walOut_r 是两道乘法寄存边界。C128 的第 4 项 Mux 将两种取数范围接到同一 32 位树输入。e8 一侧复制符号位 16 次，正好补到与 e16 相同的宽度。

> *源码 8  VdotPPA_C_128_both.sv 第 2116–2119、2153–2160 行*

```
2116    wire [31:0]  dotResult_selected_4 =
2117      e16_q
2118        ? _blocks_mac_1_io_fullProducts[31:0]
2119        : {{16{_blocks_mac_io_fullProducts[79]}}, _blocks_mac_io_fullProducts[79:64]};
2153    always @(posedge clock) begin
2154      a_q <= io_a;
2155      b_q <= io_b;
2156      e16_q <= io_e16;
2157      io_result_REG <=
2158        {64'h0,
2159         e16_q ? {{29{dotResult_labTreeL3_0[34]}}, dotResult_labTreeL3_0[34:32]} : 32'h0,
2160         dotResult_labTreeL3_0[31:0]};
```

C128 的评估顶层用 e16_q 同时驱动乘法类型、树前 Mux 和结果拼接。乘积跨过两道乘法寄存后，输入寄存器里的 e16_q 可能已被后一个请求覆盖。连续交替输入 e8 和 e16 时，应逐拍核对该选择信号与 fullProducts 的对应关系。该顶层用于 PPA 评估，四版整核逐拍功能覆盖仍须看相应仿真记录。

# 第 6 章  源码索引与评估范围

## 6.1  四方案在评估 RTL 中的对应位置

Vdot_PPA_Deliverable/03_RTL/ 中，文件名 VdotPPA_<方案>_<VLEN>_both.sv 对应四种方案和两种向量宽度，共八份双模式 RTL。表中的行号指 VLEN=128 的文件，256 位版本沿用相同的结构。

**表 4  从归约源码定位到评估 RTL**

| 方案 | Chisel 归约位置 | 128 位评估 RTL 定位 |
| --- | --- | --- |
| A | A 目录 VdotReduction.scala 第 27–35 行 | 第 2118、2139 行，两棵二叉树的末级和。第 2146–2149 行，树后选结果。 |
| B | B 目录 VdotReduction.scala 第 30–46 行 | 第 2146、2199 行，两棵树的 CSA 层。第 2218–2221 行，树后选结果。 |
| C | C 目录 VdotReductionTrees.scala 第 8–19、57–66 行 | 第 2116–2119 行，树前逐项选择。第 2150–2152 行，共享二叉树的末级和。 |
| D | D 目录 VdotReductionTrees.scala 第 8–19、68–85 行 | 第 2116–2119 行，树前逐项选择。第 2166–2181 行，共享 CSA 层和末级归约。 |

## 6.2  物理评估与整核证据的对应

物理比较采用独立 VdotPPAHarness。A 对 B 比较分立条件下的二叉树与 CSA；A 对 C 比较二叉树是否共享；C 对 D 比较共享条件下的两种算术组织。该结构解释不能替代具体标准单元网表和路径报告。

VLEN=128/256 的评估电路各有独立面积、时序与功耗记录。最终整核功能主张须回到 A 的匹配构建；第三阶段 NEMU Difftest 不验证 Innovus 网表。旧评估 C128 的模式控制问题见第 5.2 节，只限定该评估顶层的逐拍使用，不据此推断最终 A 的控制行为。

# 第 7 章  DC 综合与布局布线结果

## 7.1  约束、工艺与综合结果

标准 1.0 ns 批次覆盖 A～D 与 VLEN=128、256。素材 README 登记工艺库为 TSMC 28 nm HPC+（tcbn28hpcplusbwp30p140），并给出统一的综合与布线流程；图 7-1 的 A128 摘录标注 DC T-2022.03-SP2、Innovus 20.10，DC setup 为 SSG 0.81 V、125 ℃，理想时钟，setup uncertainty 为 0.100 ns。

统一工艺库、目标周期和分析视图来自标准批次说明；A128 可与图 7-1 互证，其余点只有汇总 CSV。早期交付包的同名 1.0 ns 点采用另一批脚本和时序条件，其原报告不作为本章单点证据。【待补充：缺少标准批次逐点 SDC／MMMC、综合与布线脚本、运行日志以及功耗活动率】

**表 5  DC 综合结果（1.0 ns）**

| VLEN / 方案 | 总面积
(μm²) | 归约＋顶层
(μm²) | Setup 裕量
(ns) | 到达时间
(ns) | 动态功耗
(mW) | 漏电功耗
(mW) |
| --- | --- | --- | --- | --- | --- | --- |
| 128/A | 9548.41 | 1192.09 | 0.0 | 0.88 | 6.3113 | 0.5457 |
| 128/B | 9916.83 | 1563.91 | 0.0 | 0.88 | 6.3818 | 0.5817 |
| 128/C | 9628.79 | 1271.47 | 0.0 | 0.89 | 6.3222 | 0.5514 |
| 128/D | 9669.37 | 1314.31 | 0.0 | 0.88 | 6.3362 | 0.5591 |
| 256/A | 19071.99 | 2373.71 | 0.0 | 0.89 | 12.5694 | 1.0929 |
| 256/B | 19838.32 | 3129.08 | 0.0 | 0.88 | 12.7042 | 1.1594 |
| 256/C | 19242.47 | 2533.1 | 0.0 | 0.88 | 12.5684 | 1.1021 |
| 256/D | 19340.37 | 2630.0 | 0.0 | 0.88 | 12.5769 | 1.1143 |

> *来源  PPT_素材_标准1ns_v2.zip 内 dc_std_1ns.csv。归约＋顶层面积采用汇总中的 pure_tree_area_um2，口径为顶层总面积扣除 MAC 实例面积，仍含顶层寄存器、选择与格式处理。*

两种 VLEN 的 DC 总面积均按 A、C、D、B 从小到大排列。以 VLEN=128 为例，扣除 MAC 后，A 为 1192.09 μm²，C 为 1271.47 μm²。C 将 e8 乘积先扩到 32 位，再逐项用 Mux 选入共享树。扩宽和选择逻辑可能抵消共用一棵树省下的面积，现有报告没有单列 Mux 的面积。

## 7.2  布线后面积、时序与功耗

A128 摘录的布线后时序使用 OCV 和 QRC 寄生参数。setup 在 av_slow（SSG、125 ℃）分析，hold 在 av_fast（FFG、−40 ℃）分析。图 7-1 所示的 setup/hold 路径分别采用 0.050 ns 和 0.030 ns 的不确定度。

**表 6  布线后 PPA（1.0 ns）**

| VLEN / 方案 | 总面积
(μm²) | 归约＋顶层
(μm²) | Setup 裕量
(ns) | Hold 裕量
(ns) | 总功耗
(mW) |
| --- | --- | --- | --- | --- | --- |
| 128/A | 10054.17 | 1638.63 | 0.001 | 0.0 | 12.1253 |
| 128/B | 10436.83 | 2024.06 | -0.003 | 0.0 | 12.4639 |
| 128/C | 10140.98 | 1722.8 | -0.0 | 0.001 | 12.2233 |
| 128/D | 10263.33 | 1842.37 | -0.001 | -0.0 | 12.3797 |
| 256/A | 20208.51 | 3365.33 | -0.0 | 0.0 | 25.1577 |
| 256/B | 20934.02 | 4073.2 | -0.003 | 0.0 | 25.9737 |
| 256/C | 20351.27 | 3501.92 | -0.0 | 0.0 | 25.1125 |
| 256/D | 20603.9 | 3766.64 | -0.0 | 0.0 | 25.6319 |

> *来源  PPT_素材_标准1ns_v2.zip 内 pr_std_1ns.csv（total_area_um2、pure_tree_area_um2、setup_slack_ns、hold_slack_ns、total_power_mW）。总面积用标准单元面积口径；保留 CSV 的 -0.0 记法。*

**表 7  综合至布线后的标准单元面积增量**

| VLEN / 方案 | DC 面积 (μm²) | P&R 面积 (μm²) | 增加 (μm²) |
| --- | --- | --- | --- |
| 128/A | 9548.41 | 10054.17 | 505.76 |
| 128/B | 9916.83 | 10436.83 | 520.00 |
| 128/C | 9628.79 | 10140.98 | 512.19 |
| 128/D | 9669.37 | 10263.33 | 593.96 |
| 256/A | 19071.99 | 20208.51 | 1136.52 |
| 256/B | 19838.32 | 20934.02 | 1095.70 |
| 256/C | 19242.47 | 20351.27 | 1108.80 |
| 256/D | 19340.37 | 20603.9 | 1263.53 |

> *来源  标准批次 dc_std_1ns.csv 与 pr_std_1ns.csv 的 total_area_um2；增量为同点相减。*

布线后，面积次序仍为 A、C、D、B。VLEN=128 的最低总功耗来自 A，为 12.1253 mW。VLEN=256 的最低值来自 C，为 25.1125 mW，A 为 25.1577 mW。

## 7.3  综合与布线结果的差异

A128 从 DC 到 P&R 的总面积增加 505.76 μm²，扣除 MAC 的部分增加 446.54 μm²。差值取自两份标准批次 CSV 的同名点。布线流程包括 CTS 和后续优化，报告未拆出每项操作的面积贡献。

A128 的数据到达时间在 DC 摘录中为 0.88 ns，布线后为 0.926 ns。两条路径分别终止于 walOut_r_reg[95] 和 walOut_r_reg[31]，时钟处理和 setup 不确定度也不同，不能用这个差值单独量出寄生延迟。布线后要求时间为 0.927 ns，所示路径剩余 0.001 ns（图 7-1、两份标准批次 CSV）。

A128 的 DC 动态功耗为 6.3113 mW，漏电为 0.5457 mW；布线后汇总为 12.1253 mW 总功耗。两阶段功耗字段和时钟、寄生条件不同，不将这些数值直接用作精确的前后功耗增量。【待补充：缺少同批次活动率、激励及功耗分项】

**表 8  当前时序数据的证据范围**

| 指标 | 记录与使用口径 |
| --- | --- |
| Setup / hold | 表 5、6 登记 CSV 的 slack 字段。A128 摘录显示所列 setup/hold 检查为 MET。B128、B256 的 setup 为 -0.003 ns，D128 为 -0.001 ns。 |
| 完整时序与物理检查 | 【待补充：缺少全点同批 WNS/TNS、setup/hold 违例数、利用率及 DRC 报告】。四舍五入后的 0.0／-0.0 不能判断全点状态。 |
| 最高频率 Fmax | 1.0 ns 为约束点。当前材料未提供同一网表与分析条件下的过频扫描结果，Fmax 尚未给出。 |

标准批次素材说明写有“全部 8 个设计点 0 违例收敛”，同包 pr_std_1ns.csv 却给出 B128、B256、D128 的负 setup 裕量，也有若干记作 -0.0 的记录。两份记录不一致，本文保留原值并列出问题。【待补充：缺少同批八点的原精度 STA 报告、时序约束与运行记录】

## 7.4  原始证据与版图

![](assets/doc08/media/image1.png)

**图 7-1  A128、1.0 ns 的 DC 与 Innovus 报告摘录（路径与层次面积）**

图 7-1 对应素材包的 04_DC与Innovus签核报告证据_A128.png。所示 setup 路径的终点落在复用乘法块内，不能把它描述为归约树延迟。图中所列检查只适用于给出的路径和视图。

![](assets/doc08/media/image2.png)

**图 7-2  Design Vision 的 VdotPPAHarness 路径与裕量分布**

图 7-2 显示两块 VIMac64b，以及从 Wallace 中间寄存器引出的代表性路径。截图未标方案和完整约束，综合对比数据取自表 5 所引 CSV。

![](assets/doc08/media/image3.png)

**图 7-3  VLEN=128、1.0 ns 四方案布线及路径截图**

图 7-3 对应素材包的 05_四方案版图与关键路径对比_VLEN128.png。整数标注和表 6 的精确值采用不同显示精度；图中“纯树”仍指归约和顶层逻辑的合计。高亮线用于定位，具体起终点和逻辑归属需查 STA 报告。

![](assets/doc08/media/image4.png)

**图 7-4  VLEN=128、1.0 ns 四方案模块分色版图**

图 7-4 对应素材包的 06_四方案模块分色版图对比_VLEN128.png。绿色和品红色区分两块 VIMac64b，红色表示归约与顶层，黄色标记 I/O 引脚。配色只说明物理分布。

## 7.5  最终方案选择

最终选择 A（分立二叉树）。两种 VLEN 下，A 在 DC 与布线后的标准单元总面积和“归约＋顶层”面积都最小。对实际整核验证所用的 VLEN=128，A 的布线后总功耗也最低，且 A128 摘录所示 setup 与 hold 检查为 MET。以上是面积优先、同时考察目标周期与功耗的选择（表 5、表 6、图 7-1）。

A 并非每项都领先。VLEN=256 时，C 的布线后总功耗为 25.1125 mW，低于 A 的 25.1577 mW；同组 A、C 的 setup 在 CSV 均显示 -0.0 ns，不能按显示值区分时序。早期 1.0 ns 批次中 C 的 setup 负裕量更小；两批结果的流程条件不同，不能用旧批排名替代标准批结论，也没有足够数据比较方案的最高频率。

选型依据来自独立顶层的 PPA；第三阶段协同仿真用于整核 RTL 功能与程序周期核对。若后续整核 STA 表明 vdot 路径限制主频，再用匹配的 SDC、分析角和后端设置比较方案余量。目前没有整核时序签核证据。

# 第 8 章  交付批次、原始记录与结论

## 8.1  标准批次与历史批次分开登记

Vdot_PPA_Deliverable.tar.gz 的综合/布线原报告属于早期批次；标准 1.0 ns 重跑以 PPT_素材_标准1ns_v2.zip 的两份 CSV、条件说明和 A128 截图为准。设计名相同不保证输入网表、uncertainty、优化阶段、时钟状态和功耗活动率相同。

例如旧批 A_128_both_1.0 的布线后 setup 为 −0.081 ns，标准批同名点为 0.001 ns。比较必须在批次内进行；两值之差不能归因于唯一因素，也不能据其推断结构的绝对 Fmax。

## 8.2  从报告追到结论

**表 9  数据、源码与物理证据位置**

| 材料 | 可核对的内容 | 不能替代的记录 |
| --- | --- | --- |
| vdot-four-schemes.zip | A～D 的归约源码、整核替换片段、原型调用。 | 最终整核提交/构建哈希。 |
| 标准批 dc_std_1ns.csv | 逐点 total/mac/pure_tree 面积、setup、到达、动态/漏电。 | 所有点的原始 DC 日志、SDC、网表对应。 |
| 标准批 pr_std_1ns.csv | 逐点标准单元面积、setup/hold、要求/到达时间与总功耗。 | 原精度全路径 WNS/TNS、违例数、DRC/利用率。 |
| A128 DC/Innovus 图 | 展示路径及层次面积，同点读数可互证。 | 其他七点的条件与全路径时序。 |
| 历史交付包及 DEF | 历史脚本、RTL、网表、报告和版图。 | 标准批同名点的网表和 DEF。 |

## 8.3  取舍与尚未证实的事项

在标准批汇总口径内，A 的面积优势在两种 VLEN、综合和布线后均成立。VLEN=256 的 C 功耗更低，因此选择 A 是当前面积优先、同时检查时序证据的工程取舍，不是所有 PPA 维度都最优。

缺少多次运行统计，不能把 A/C 的裕量差直接称作随机噪声；也不能因共享树有额外 Mux 就断言它必然慢于分立树。实际网表重构、驱动选择、扇出、布线和路径起终点都要结合报告。

> *【待补充：标准批逐点 SDC/MMMC、网表/约束哈希、完整时序、功耗设置与 DRC/利用率】。当前证据不登记整核 Fmax、门级功能通过或最终 A 的整核后端签核。*

# 附录 A  早期 Vivado 单元级时序记录

> *来源：原提交《第二阶段-vdot.vv基础测试报告》第 6 章。该记录保留供过程回顾，不参与本报告标准 ASIC 批次的 A～D 排名；器件、约束、顶层和被测版本均与 ASIC PPA 不同。*

## A.1  历史配置与适用范围

测试顶层直接例化 VIMacU，并将 VimacType.vdot 送到输入级和输出级控制。Vivado 分析完整乘积、归约和结果寄存器之间的路径。测试顶层的范围止于 VIMacU 及其外围连接。

**表 A-1  Vivado 单元级时序设置（历史记录）**

| 项目 | 配置 |
| --- | --- |
| Vivado | 2023.1 |
| 器件 | xc7a100tcsg324-1 |
| 时钟约束 | create_clock -period 10.000 |
| 实现状态 | Routed |
| 顶层 | vdot_timing_top |
| 操作类型 | VimacType.vdot = 0x067 |

## A.2  原报告的时序汇总

**表 A-2  实现后建立时间裕量（历史记录）**

| 设计 | WNS/ns | TNS/ns | 失败端点 | 结论 |
| --- | --- | --- | --- | --- |
| vdot 单元 | 1.973 | 0.000 | 0 | 约束满足 |
| vmul 对照 | 5.581 | 0.000 | 0 | 约束满足 |

两份报告均显示 “All user specified timing constraints are met”。vdot 在 10 ns（100 MHz）约束下的最差建立时间裕量为 1.973 ns。

## A.3  原报告的最差路径

**表 A-3  vdot 与 vmul 最差路径（历史记录）**

| 属性 | vdot 单元 | vmul 对照 |
| --- | --- | --- |
| Slack | 1.973 ns | 5.581 ns |
| 起点 | walOut_r_reg[97]/C | vs1_q_reg[1]/C |
| 终点 | dot_reg[31]/D | wallaceOut_mid_reg/D |
| 数据路径延迟 | 7.452 ns | 4.373 ns |
| 逻辑级数 | 10 | 3 |
| 路径类型 | Setup / Max | Setup / Max |

vdot 的最差路径从 walOut 对应的寄存器出发，经加法树和结果整理到达 dot 寄存器。该路径为 10 级逻辑，数据路径延迟 7.452 ns。vmul 对照路径为 3 级逻辑、4.373 ns。两组均满足本次单元级时序约束。

> *本附录与最新 A 设计的联系限于完整乘积到归约这一类路径的历史观察，不代表最终双精度 A 的 FPGA 时序已经重新验证。原 Vivado 报告与项目版本的完整绑定仍以原附件核对。*
