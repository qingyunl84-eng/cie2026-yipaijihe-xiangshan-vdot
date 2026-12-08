# vdot.vv 自定义点积指令设计说明

> CIE 香山赛道第二阶段  方案 A 的指令语义、微架构与数据通路

团队：一拍即合

## 阅读目录

- **[第 1 章  设计需求与摘要](#第-1-章-设计需求与摘要)**
  - [1.1  设计任务](#11-设计任务)
  - [1.2  最终设计摘要](#12-最终设计摘要)
- **[第 2 章  指令语义](#第-2-章-指令语义)**
  - [2.1  运算、配置与结果格式](#21-运算配置与结果格式)
  - [2.2  操作数与机器编码](#22-操作数与机器编码)
  - [2.3  编码筛选](#23-编码筛选)
- **[第 3 章  候选方案与选型](#第-3-章-候选方案与选型)**
  - [3.1  候选结构](#31-候选结构)
  - [3.2  PPA 条件与结果](#32-ppa-条件与结果)
  - [3.3  选型依据](#33-选型依据)
- **[第 4 章  微架构与数据通路](#第-4-章-微架构与数据通路)**
  - [4.1  译码与内部操作类型](#41-译码与内部操作类型)
  - [4.2  流水级与乘法块分工](#42-流水级与乘法块分工)
  - [4.3  完整乘积与切片](#43-完整乘积与切片)
  - [4.4  归约树与位宽](#44-归约树与位宽)
  - [4.5  结果构造、MGU 与同拍选择](#45-结果构造mgu-与同拍选择)
- **[第 5 章  源码改动](#第-5-章-源码改动)**
- **[附录　参考资料](#附录-参考资料)**

# 第 1 章  设计需求与摘要

## 1.1  设计任务

本设计为香山增加有符号整数向量点积指令 vdot.vv。一条指令读取两路向量源，计算定长点积，并将结果写入一个向量目的寄存器。

## 1.2  最终设计摘要

最终实现采用 A：分立二叉树（树后选择）。指令接入 FuType.vimac，从 VIMac64b 已寄存的完整乘积取数，由 VIMacU 外层组合归约，不新增乘法块或归约流水级。VLEN=128 是整核交付配置，VLEN=256 是独立电路评估配置；两者分别计算 8 项、16 项。e8 和 e16 模式分别写低 32 位和低 64 位，其余位清零。A 按面积优先选定，PPA 对照见第 3 章。

# 第 2 章  指令语义

## 2.1  运算、配置与结果格式

vdot.vv 计算两个源向量同下标元素的有符号完整乘积之和，每条指令从零累加。记 N = VLEN / 16，则结果为 Σ(i=0…N−1) signed_SEW(vs2[i]) × signed_SEW(vs1[i])。两路源均按当前 SEW 的补码解释。

**表 1  指令语义与合法配置**

| 规格项 | e8 模式 | e16 模式 |
| --- | --- | --- |
| SEW | 8 位有符号整数 | 16 位有符号整数 |
| 参与项数 N | VLEN / 16 | VLEN / 16 |
| 每路源取数 | 低 VLEN/2 位 | 完整 VLEN 位 |
| VLEN=128 / 256 | 8 项 / 16 项 | 8 项 / 16 项 |
| LMUL、vill | m1，vill=0 | m1，vill=0 |
| vl | 设计规格要求 vl=N；不满足应触发非法指令 | 同 e8 |
| vstart、vm | vstart=0，vm=1；无掩码 | 同 e8 |
| vta、vma | vta 不改变字段外清零；vm=1，vma 不参与结果生成 | 同 e8 |
| 结果字段 | vd[31:0]，32 位补码 | vd[63:0]，64 位补码 |
| 字段外写回、目标读取 | 其余位写零；不读目的寄存器先前值 | 同 e8 |

设计考虑。 低半部取数是 e8 模式的指令约定。两种模式以相同的 N 项执行：e16 的 N 个元素占 N×16=VLEN 位，e8 的 N 个元素只占 N×8=VLEN/2 位。乘法块能输出对应源块内的全部乘积，外层按 N 取项。归约的数据项数由 VLEN 决定；vl 用于合法性约束，不用于动态截短归约。

标准 vredsum.vs 对活动源元素做加法归约，使用 vs1[0] 作初值，并把结果写入 vd[0]。本指令先逐项相乘，再从零求和，按上表写完整的目的向量。源或目的寄存器编号由编码字段指定。

## 2.2  操作数与机器编码

本项目在 OP-V 的 OPMVV 格式中分配 vdot.vv。0x3a1121d7 对应 vdot.vv v3, v1, v2（汇编顺序为 vd、vs2、vs1）；测试汇编以 .word 0x3a1121d7 发出该指令。

**表 2  外部编码字段**

| 位段 | 字段 | 值 |
| --- | --- | --- |
| [31:26] | funct6 | 001110 |
| [25] | vm | 1 |
| [24:20] | vs2 | 向量源寄存器编号 |
| [19:15] | vs1 | 向量源寄存器编号 |
| [14:12] | funct3 | 010，OPMVV |
| [11:7] | vd | 向量目的寄存器编号 |
| [6:0] | opcode | 1010111，OP-V |

## 2.3  编码筛选

编码筛选同时检查工具数据库中的标准指令和目标香山译码表。对两个 BitPat，若存在共同固定且取值相反的位，则它们的匹配范围不相交。所查范围内 001110 未报重叠；筛选中 000000 与 VREDSUM.VS 重叠，001100 与 VCLMUL.VV 重叠。该分配的适用范围为本工程所用的指令集合。

> *筛选表达式：BitPat 交集判定。*

```
((a.value ^ b.value) & a.mask & b.mask) == BigInt(0)
```

# 第 3 章  候选方案与选型

## 3.1  候选结构

四案使用相同的输入分块和乘法计算边界。每个 VIMac64b 实例接收两路各 64 位的源分块，将完整乘积经 walOut 寄存后交给外层。归约与字段整理均为组合逻辑。独立 PPA 顶层为四案统一设置输入、结果寄存器，并复用乘法块内的两道乘法寄存边界。

A：分立二叉树（树后选择）。 e8 取各源低半部对应的 16 位完整乘积，e16 取全源对应的 32 位完整乘积。两种模式各用一棵按输入宽度生长的二叉加法树。两路分别构造完整向量，再按模式选一路；树内不插寄存器。

结构：e8 乘积 → e8 二叉树 → 32 位结果字段；e16 乘积 → e16 二叉树 → 64 位结果字段；两路整理后送树后选择。

B：分立 CSA 压缩树（树后选择）。 取数和双树组织与 A 相同。每路先将乘积符号扩展到对应总和位宽，再用 3:2 压缩减少操作数行数。各树压到两行后以末级进位传播加法求和，整理成各自的结果向量并在树后选择；树内不插寄存器。

结构：两组乘积 → 各自扩宽 → 各自 CSA 压缩与末级加法 → 各自结果整理 → 树后选择。

C：共享二叉树（树前选择）。 每个下标同时连接 e8 和 e16 的乘积切片，e8 切片先符号扩展到 32 位。逐项 Mux 选择一组 32 位输入，再送入共用的二叉加法树。共用总和按模式保留低 32 位或低 64 位，其余位清零；树内不插寄存器。

结构：两种乘积切片 → e8 扩到 32 位 → 逐项选择 → 共享二叉树 → 按模式整理结果。

D：共享 CSA 压缩树（树前选择）。 取数和逐项 Mux 与 C 相同。选中的 32 位乘积先扩到总和位宽，再进入共用的 CSA 压缩树与末级加法。输出按模式构造结果字段；树内不插寄存器。

结构：两种乘积切片 → e8 扩到 32 位 → 逐项选择 → 共享 CSA 压缩与末级加法 → 按模式整理结果。

**表 3  候选归约结构对比**

| 方案 | 结构特点 | 实现复杂度与扩展性（结构比较） |
| --- | --- | --- |
| A：分立二叉树（树后选择） | 两套逐级加宽的二叉树 | 取数与归约可按项数参数化；增加 SEW 模式时须增设对应归约与出口选择 |
| B：分立 CSA 压缩树（树后选择） | 两套定宽压缩与末级加法 | 须管理符号扩展、进位移位和末级位宽；增加模式时须增设相应压缩路径 |
| C：共享二叉树（树前选择） | 逐项选择后共用一棵二叉树 | 新增模式须扩充逐项选择与输出整理；共享树以支持的乘积位宽为基准 |
| D：共享 CSA 压缩树（树前选择） | 逐项选择后共用一套压缩与末级加法 | 同时管理模式选择、定宽压缩及末级加法；增加模式须重审共享宽度 |

## 3.2  PPA 条件与结果

比较使用独立 VdotPPAHarness，在 TSMC 28 nm HPC+（tcbn28hpcplusbwp30p140）上对四案分别生成 VLEN=128、256，目标周期均为 1.0 ns。A128 报告的工具为 DC T-2022.03-SP2 与 Innovus 20.10；DC setup 采用 SSG、0.81 V、125 ℃、理想时钟及 0.100 ns 不确定度。布线后采用 OCV 与 QRC 寄生参数，A128 的 setup/hold 分别使用 av_slow（SSG、125 ℃）、av_fast（FFG、−40 ℃）视图，不确定度分别为 0.050 ns、0.030 ns。标准批次采用统一流程，以上具体时序设置为 A128 的记录。

DC 综合数据。 面积为标准单元面积；“归约＋顶层”等于总面积减去 MAC 实例面积，含顶层寄存器、选择及字段整理。功耗两列分别列出动态和漏电。数值取自同批 DC 数据表 dc_std_1ns.csv。

**表 4  DC 综合结果（1.0 ns）**

| VLEN / 方案 | 总面积 μm² | 归约＋顶层 μm² | Setup ns | 动态 mW | 漏电 mW |
| --- | --- | --- | --- | --- | --- |
| 128 / A | 9548.41 | 1192.09 | 0.0 | 6.3113 | 0.5457 |
| 128 / B | 9916.83 | 1563.91 | 0.0 | 6.3818 | 0.5817 |
| 128 / C | 9628.79 | 1271.47 | 0.0 | 6.3222 | 0.5514 |
| 128 / D | 9669.37 | 1314.31 | 0.0 | 6.3362 | 0.5591 |
| 256 / A | 19071.99 | 2373.71 | 0.0 | 12.5694 | 1.0929 |
| 256 / B | 19838.32 | 3129.08 | 0.0 | 12.7042 | 1.1594 |
| 256 / C | 19242.47 | 2533.1 | 0.0 | 12.5684 | 1.1021 |
| 256 / D | 19340.37 | 2630.0 | 0.0 | 12.5769 | 1.1143 |

Innovus 布线后数据。 面积口径同上，功耗列为总功耗。裕量保留数据表显示精度，包括 −0.0。数值取自同批布线后数据表 pr_std_1ns.csv。

**表 5  Innovus 布线后结果（1.0 ns）**

| VLEN / 方案 | 总面积 μm² | 归约＋顶层 μm² | Setup ns | Hold ns | 总功耗 mW |
| --- | --- | --- | --- | --- | --- |
| 128 / A | 10054.17 | 1638.63 | 0.001 | 0.0 | 12.1253 |
| 128 / B | 10436.83 | 2024.06 | −0.003 | 0.0 | 12.4639 |
| 128 / C | 10140.98 | 1722.8 | −0.0 | 0.001 | 12.2233 |
| 128 / D | 10263.33 | 1842.37 | −0.001 | −0.0 | 12.3797 |
| 256 / A | 20208.51 | 3365.33 | −0.0 | 0.0 | 25.1577 |
| 256 / B | 20934.02 | 4073.2 | −0.003 | 0.0 | 25.9737 |
| 256 / C | 20351.27 | 3501.92 | −0.0 | 0.0 | 25.1125 |
| 256 / D | 20603.9 | 3766.64 | −0.0 | 0.0 | 25.6319 |

## 3.3  选型依据

VLEN=128 布线后，A 的标准单元总面积和归约＋顶层面积均最小，比面积次低的 C 分别少 0.86% 和 4.89%。A 的布线后总功耗也最低（12.1253 mW）。

VLEN=256 下，A 的综合与布线后面积仍最小；C 的布线后总功耗略低（25.1125 mW 对 25.1577 mW）。因此以交付宽度下的面积为首要选型依据。

A128 的布线后 setup 裕量为 +0.001 ns、hold 裕量为 0.0 ns（报告显示精度）。表 4、表 5 均为独立 VdotPPAHarness 的结果，不能据此推断整核时序或最高频率。

# 第 4 章  微架构与数据通路

## 4.1  译码与内部操作类型

指令进入香山的 OPMVV 译码表，经 FuType.vimac 送到 VIMac。模板各参数依次指定目的寄存器先前值读取、功能单元、内部操作类型、整数写使能、向量写使能、掩码写使能和微操作拆分。首项 F 关闭目的寄存器先前值读取；向量写使能为 T，拆分类型为 VEC_VVV。

> *XiangShan / decode/Instructions.scala，Xvdot.VDOT_VV。*

```
 object Xvdot {
   def VDOT_VV = BitPat("b0011101??????????010?????1010111")
 }
```

> *XiangShan / decode/VecDecoder.scala，opmvv。*

```
 val opmvv: Array[(BitPat, XSDecodeBase)] = Array(
   VDOT_VV      -> OPMVV(F, FuType.vimac, VimacType.vdot, F, T, F, UopSplitType.VEC_VVV),
```

VimacType.vdot 是 9 位内部类型，展开为 00_110_0_111。字段依次为两位保留位、vs2 类型、vs1 类型、vd 类型、格式及三位操作码；两个源为 INT.S，目的类型为 INT.X，格式为非加宽 FMT.VVV。目的类型与译码的读取使能分开设置。内部操作码 111 由译码映射获得，与指令的外部 funct6 属于不同层。

> *YunSuan / package.scala，VimacType.vdot。*

```
 // 公共内部类型：有符号源，非加宽 VVV 格式。
 def vdot = LiteralCat(0.U(2.W), INT.S, INT.S, INT.X, FMT.VVV, VimacOpcode.vdot)
```

> *YunSuan / encoding/Opcode/VimacOpcode.scala，vdot。*

```
   def vsmul   = "b110".U(width.W)
     // 自定义有符号点积；在香山 VIMacU 中使用独立计算分支。
   def vdot    = "b111".U(width.W)
```

对 111，谓词 highHalf、isMacc、isSub、isFixP、overWriteMultiplicand 均为 false。乘法块据此使用普通乘法的控制组合：不加目的寄存器先前值，不取反，不做定点舍入与饱和，也不交换 vs2 与目的寄存器先前值。highHalf=false 的截取结果留给公共路径，点积分支直接读取完整乘积。

> *XiangShan / fu/wrapper/VIMacU.scala，乘法块控制连线。*

```
   mod.io.highHalf    := VimacOpcode.highHalf(opcode)
   mod.io.isMacc      := VimacOpcode.isMacc(opcode)
   mod.io.isSub       := VimacOpcode.isSub(opcode)
   mod.io.widen       := widen
   mod.io.isFixP      := VimacOpcode.isFixP(opcode)
```

## 4.2  流水级与乘法块分工

VIMac 保持乘法流水不变，归约放在 VIMacU 外层的乘积寄存输出之后，统一管理全局下标和跨块取数。

**表 6  VIMac 流水级和算术边界**

| 流水位置 | 数据与控制动作 |
| --- | --- |
| S0 源选择 | 依据非加宽配置分块，每个 VIMac64b 实例从两路源各取 64 位 |
| S1 乘法 | 复用 Booth 编码、部分积压缩和最终加法，形成 sum_wo |
| S2 乘积寄存输出 | fireS1 使能 walOut 更新；fullProducts 引出完整乘积 |
| S2 组合归约与出口 | 按源下标取项，经两棵归约树和格式整理，用同拍 SEW 选结果，再按同拍操作类型选择写回分支 |

**表 7  两种 VLEN 的乘法块分工**

| VLEN | 乘法块 | 每路源位段 | e8 参与项下标 | e16 参与项下标 |
| --- | --- | --- | --- | --- |
| 128 | 0 | [63:0] | 0–7 | 0–3 |
| 128 | 1 | [127:64] | 不参与 | 4–7 |
| 256 | 0 | [63:0] | 0–7 | 0–3 |
| 256 | 1 | [127:64] | 8–15 | 4–7 |
| 256 | 2 | [191:128] | 不参与 | 8–11 |
| 256 | 3 | [255:192] | 不参与 | 12–15 |

## 4.3  完整乘积与切片

点积取数点是逐元素截取前的 walOut。例如 127×127 的完整乘积为 16129，只取低 8 位则为 1；随后普通结果还可能经过 MGU 合并，故点积从同一个寄存边界另引 fullProducts。每块的 128 位端口在 e8 时打包八个 16 位完整乘积，在 e16 时打包四个 32 位完整乘积，低下标放在低位。

> *YunSuan / vectorIMAC/VIMac64b.scala，e8 截取、fullProducts 和 walOut。*

```
 sewS2.is8  -> VecInit(UIntSplit(walOut, 16).map(x => Mux(highHalfS2, x(15, 8), x(7, 0)))).asUInt
   // 引出截取前的乘法/乘加中间结果，与原有 vd 使用相同的流水线时刻。
   // 点积配置下（有符号 e8、非乘加），包含八份完整的 16 位乘积，低索引在低位。
   val fullProducts = Output(UInt(128.W))
 val walOut = Wire(UInt(128.W))
 walOut := RegEnable(sum_wo.asUInt, fireS1)
 // 仅增加连线，复用已有寄存器输出，不新增乘法器或流水级。
 io.fullProducts := walOut
```

全局下标 i 对应块号 ⌊i/(64/SEW)⌋，块内起始位为 (i mod (64/SEW))×(2×SEW)。先切出完整乘积，再用 .asSInt 按补码解读。例如 i=4 在 e8 取块 0 的 [79:64]，在 e16 取块 1 的 [31:0]。16 位全 1 表示有符号 −1；按无符号解读则为 65535。

> *XiangShan / fu/wrapper/VdotReduction.scala，elementsPerBlock、productBits、products。*

```
     val elementsPerBlock = 64 / sew
     val productBits = 2 * sew
     val products = Vector.tabulate(elements) { i =>
       val block = blocks(i / elementsPerBlock)
       val low = (i % elementsPerBlock) * productBits
       block(low + productBits - 1, low).asSInt
     }
```

## 4.4  归约树与位宽

两个 SEW 模式各使用一棵由 reduceTree 生成的归约树。Scala 递归在生成电路时展开：相邻两项做 SInt +&，落单项直传，直到只剩一个总和。八项为 8→4→2→1，十六项增加一层；每层多保留一位。通路位宽按 2×SEW + ceil(log₂N) 留足，require 在生成电路时检查项数、输入总线和结果字段容量。

> *XiangShan / fu/wrapper/VdotReduction.scala，dotSum（第 27 行）、reduceTree（第 33 行）。*

```
    val dotSum = reduceTree(products, level = 1)

  private def reduceTree(terms: Vector[SInt], level: Int): SInt = {
    if (terms.size == 1) terms.head
    else {
      val next = terms.grouped(2).zipWithIndex.map { case (pair, index) =>
        if (pair.size == 1) pair.head
        else (pair.head +& pair(1)).suggestName(s"dotTreeL${level}_${index}")
      }.toVector
      reduceTree(next, level + 1)
    }
  }
```

**表 8  归约树位宽与结果字段**

| 模式及项数 | 逐层位宽 | 结果字段宽度 |
| --- | --- | --- |
| e8，8 项 | 16→17→18→19 | 32 位 |
| e16，8 项 | 32→33→34→35 | 64 位 |
| e8，16 项 | 16→17→18→19→20 | 32 位 |
| e16，16 项 | 32→33→34→35→36 | 64 位 |

位宽边界。VLEN=128 时，e16 的八对 −32768 × −32768 相加得到 2³³（0x0000000200000000）。34 位有符号数的最大值为 2³³−1，因此这八项求和至少需要 35 位。写回时再把总和符号扩展到 vd[63:0]，vd[127:64] 填零。

## 4.5  结果构造、MGU 与同拍选择

每棵树先在 SInt 上符号扩展到结果字段，再以 asUInt 保留位串，以 UInt.pad 将字段之外补零。以总和 −20 为例，e8 的结果字段为 0xFFFFFFEC，e16 为 0xFFFFFFFFFFFFFFEC，其余位均为零。

> *XiangShan / fu/wrapper/：VdotReduction.scala 第 29 行、VIMacU.scala 第 131 行。*

```
    dotSum.pad(resultBits).asUInt.pad(destBits)

  private val dotElements = dataWidth / 16
  private val dotFullProducts = vimacs.map(_.io.fullProducts)
  private val dotResultE8 = VdotReduction(
    dotFullProducts, sew = 8, elements = dotElements, resultBits = 32, destBits = dataWidth
  )
  private val dotResultE16 = VdotReduction(
    dotFullProducts, sew = 16, elements = dotElements, resultBits = 64, destBits = dataWidth
  )
  private val dotResult = Mux(outVecCtrl.vsew === VSew.e16, dotResultE16, dotResultE8)
```

出口用同拍 outVecCtrl.vsew 选择 e8 或 e16 结果，再用 outCtrl.fuOpType 识别点积。点积分支直接写回 dotResult；普通乘法与乘加仍由 MGU 执行掩码、尾部与目的寄存器先前值的合并。

> *XiangShan / fu/wrapper/VIMacU.scala，outIsVdot（第 128 行）与配置检查（第 171 行）。*

```
  private val outIsVdot = outCtrl.fuOpType === VimacType.vdot
  private val dotSewValid = (outVecCtrl.vsew === VSew.e8) || (outVecCtrl.vsew === VSew.e16)
  private val dotConfigIllegal = outVecCtrl.vill ||
    !dotSewValid ||
    (outVlmul =/= VLmul.m1) ||
    (outVl =/= dotElements.U) ||
    (outVstart =/= 0.U) ||
    !outVm
  io.out.bits.ctrl.exceptionVec.get(ExceptionNO.illegalInstr) :=
    Mux(outIsVdot, dotConfigIllegal, mgu.io.out.illegal)
```

点积只接受表 1 所列配置。出口根据与结果同拍的 vill、SEW、LMUL、vl、vstart 和 vm 生成 dotConfigIllegal，并将其送入非法指令异常位；普通乘法与乘加保留 MGU 的异常输出。两条数据路径在写回 Mux 汇合，见图 1。

![](assets/doc07/media/image1.png)

**图 1  方案 A 的分立归约、结果字段与写回选择**

# 第 5 章  源码改动

**表 9  RTL 文件清单**

| 文件 | 仓库 | 改动内容 | 对既有指令的影响 |
| --- | --- | --- | --- |
| decode/Instructions.scala | XiangShan | 定义 Xvdot 的 BitPat | 追加匹配模式 |
| decode/VecDecoder.scala | XiangShan | 将 OPMVV 条目映射到 VIMac | 追加译码条目 |
| fu/wrapper/VIMacU.scala | XiangShan | 接入两棵归约树与数据、异常、饱和选择 | 增加公共出口选择；既有指令走 MGU 分支 |
| fu/wrapper/VdotReduction.scala | XiangShan | 选块切片、递归归约、结果扩展 | 仅点积分支调用 |
| encoding/Opcode/VimacOpcode.scala | YunSuan | 增加内部操作码 vdot=111 | 既有操作编号及谓词不变 |
| package.scala | YunSuan | 定义完整 VimacType.vdot | 既有内部类型不变 |
| vectorIMAC/VIMac64b.scala | YunSuan | 引出 fullProducts | 增加端口；乘法算法与截取方式不变 |

# 附录　参考资料

RISC-V International，RISC-V Vector Extension 1.0。

香山开发团队，XiangShan 代码仓库与YunSuan 代码仓库。
