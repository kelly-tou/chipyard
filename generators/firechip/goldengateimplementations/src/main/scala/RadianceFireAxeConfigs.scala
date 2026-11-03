// FireAxe platform configs that split the 4-SM Radiance HBM target across two Corigine
// MimicTurbo GT (XB-10) FPGAs. This directory is symlinked into Golden Gate (see
// TARGET_COPY_TO_MIDAS_SCALA_DIRS in generators/firechip/chip/src/main/makefrag/firesim/build.mk),
// and firesim.firesim is on the PLATFORM_CONFIG package search path, so these are used directly
// as PLATFORM_CONFIG in a build recipe (sims/firesim-staging/sample_config_build_recipes.yaml).
package firesim.firesim

import org.chipsalliance.cde.config.Config
import midas._
import firesim.configs.BaseCorigineMimicTurboGTConfig

//////////////////////////////////////////////////////////////////////////////
// Radiance 4-SM HBM target (TARGET_CONFIG FireSimE4M3MxGemminiFourClusterHBMRadianceConfig)
// split across two XB-10s joined by one QSFP cable (Aurora 64b/66b, QSFP port 0 <-> QSFP port 0).
//
//   FPGA 0 = partition 0                 FPGA 1 = base partition
//   RadianceCluster_2 (SM 2)    <----->  RadianceCluster   (SM 0), RadianceCluster_1 (SM 1),
//   RadianceCluster_3 (SM 3)             Rocket host core, split L2 (host slice + 4 GPU slices),
//                                        5 FASED DRAM channels, TSI/UART/reset bridges
//
// The design is cut only at SM (RadianceCluster) boundaries, never inside an SM. An SM's ports
// are: its TileLink master into the system bus (csbus -> sbus, carries L1 misses to the GPU L2
// slices), its TileLink slave from the control bus (cbus -> ccbus: shared-memory, Gemmini MMIO,
// print buffer, flush and address-or registers), clock/reset, and the GPU soft-reset /
// "finished" level signals from the GPUResetAggregator. All of these are ready-valid or level
// signals, so the latency-insensitive FAST mode is used (one target cycle of latency injected on
// each side of the boundary; the SMs may drift by a cycle relative to each other, which is fine).
// Exact mode would be ExactMode_RadianceFourSMSplitXB10Base / ..._Partition0 and is not needed.
//
// Why 2 + 2: one SM is ~1.1M LUTs on its own (the single-SM target was ~1.42M on a U250 with the
// uncore), so four SMs plus the uncore do not fit one VU19P (~4.1M LUTs) at a routable
// utilisation, while 2 SMs (FPGA 0) and 2 SMs + uncore + L2 + 5 DRAM models (FPGA 1) each land
// well under 70%. Putting all four SMs on one FPGA would not fit.
//
// The 5 target DRAM channels (1 host slice + 4 GPU slices, one per L2 slice) all sit on the base
// FPGA and share one 4 GiB region of the XB-10's 8 GiB host DRAM (they are unified by
// MainMemoryConsts.globalName, so the five FASED instances request 4 GiB total, not 20).
//
// Module names: Chisel names the four cluster modules RadianceCluster, RadianceCluster_1,
// RadianceCluster_2 and RadianceCluster_3 (distinct modules, since each SM has its own base
// address / hart ids, so they do not dedup). Golden Gate fails loudly in the partition pass if a
// name is not found.
//////////////////////////////////////////////////////////////////////////////
class RadianceFourSMSplitXB10Config extends Config(
  new WithQSFP ++ // FPGA-to-FPGA link over the XB-10's QSFP ports (Aurora IP in the shell)
  new WithPartitionGlobalInfo(Seq(
    Seq("RadianceCluster_2", "RadianceCluster_3") // partition 0; everything else is the base
  )) ++
  new BaseCorigineMimicTurboGTConfig)

// Base partition: SMs 0 and 1, Rocket, L2s, DRAM. Build recipe xb10_radiance_4sm_hbm_split_base.
class RadianceFourSMSplitXB10Base extends Config(
  new WithPartitionBase ++
  new RadianceFourSMSplitXB10Config)

// Partition 0: SMs 2 and 3. Build recipe xb10_radiance_4sm_hbm_split_sm23.
class RadianceFourSMSplitXB10Partition0 extends Config(
  new WithPartitionIndex(0) ++
  new RadianceFourSMSplitXB10Config)

//////////////////////////////////////////////////////////////////////////////
// Bring-up variant: the 2-SM HBM target (TARGET_CONFIG
// FireSimE4M3MxGemminiTwoClusterHBMRadianceConfig) with one SM per XB-10. Same cut, same
// link, same topology shape as the 4-SM split (one QSFP edge, cut bridge 0 on both sides), but
// the FIRRTL is small enough to compile on a 32 GB machine, so use it to validate the FireAxe
// flow (bitstream build, cabling, runtime topology) before the 4-SM build.
//
//   FPGA 0 = partition 0: RadianceCluster_1 (SM 1)
//   FPGA 1 = base: RadianceCluster (SM 0), Rocket, split L2, 5 DRAM channels
//////////////////////////////////////////////////////////////////////////////
class RadianceTwoSMSplitXB10Config extends Config(
  new WithQSFP ++
  new WithPartitionGlobalInfo(Seq(Seq("RadianceCluster_1"))) ++
  new BaseCorigineMimicTurboGTConfig)

class RadianceTwoSMSplitXB10Base extends Config(
  new WithPartitionBase ++
  new RadianceTwoSMSplitXB10Config)

class RadianceTwoSMSplitXB10Partition0 extends Config(
  new WithPartitionIndex(0) ++
  new RadianceTwoSMSplitXB10Config)

//////////////////////////////////////////////////////////////////////////////
// Memory / compute split of the 2-SM HBM target (TARGET_CONFIG
// FireSimE4M3MxGemminiTwoClusterHBMRadianceConfig): BOTH SMs are extracted into partition 0,
// so one XB-10 holds all the compute and the other holds the memory system. This is the
// partition shape the team wants for the 4-SM target; the 2-SM version proves cutting several
// clusters at once (token = both SM interfaces, ~1500 bits out / ~930 bits in) without needing
// the 4-SM FIRRTL. Same link and topology shape (one QSFP edge, cut bridge 0 on both sides).
//
//   FPGA 0 = partition 0: RadianceCluster (SM 0) + RadianceCluster_1 (SM 1)
//   FPGA 1 = base: Rocket, split L2, 5 DRAM channels, reset aggregator, bridges
//////////////////////////////////////////////////////////////////////////////
class RadianceTwoSMMemComputeXB10Config extends Config(
  new WithQSFP ++
  new WithPartitionGlobalInfo(Seq(Seq("RadianceCluster", "RadianceCluster_1"))) ++
  new BaseCorigineMimicTurboGTConfig)

// Memory side. Build recipe xb10_radiance_2sm_memcompute_base.
class RadianceTwoSMMemComputeXB10Base extends Config(
  new WithPartitionBase ++
  new RadianceTwoSMMemComputeXB10Config)

// Compute side (both SMs). Build recipe xb10_radiance_2sm_memcompute_sms.
class RadianceTwoSMMemComputeXB10Partition0 extends Config(
  new WithPartitionIndex(0) ++
  new RadianceTwoSMMemComputeXB10Config)

//////////////////////////////////////////////////////////////////////////////
// Memory / compute split of the 4-SM HBM target (TARGET_CONFIG FireSimRadianceHBMConfig =
// chipyard.RadianceHBMConfig: 4 SMs, 8 GPU L2 slices x 2 DRAM channels, radiance >= aae208c where
// the Muon L0 lives in LUTRAM). All four SMs are extracted into partition 0; the base keeps Rocket,
// the split L2 (1 host + 8 GPU slices), the 17 FASED DRAM channels, the reset aggregator and the
// host bridges. Token = four SM interfaces (~3000 bits out / ~1860 bits in, 12 + 8 link slices).
//
//   FPGA 0 = partition 0: RadianceCluster (SM 0) .. RadianceCluster_3 (SM 3)
//   FPGA 1 = base: Rocket, split L2, 17 DRAM channels, reset aggregator, bridges
//////////////////////////////////////////////////////////////////////////////
class RadianceFourSMMemComputeXB10Config extends Config(
  new WithQSFP ++
  new WithPartitionGlobalInfo(Seq(
    Seq("RadianceCluster", "RadianceCluster_1", "RadianceCluster_2", "RadianceCluster_3"))) ++
  new BaseCorigineMimicTurboGTConfig)

// Memory side. Build recipe xb10_radiance_4sm_memcompute_base.
class RadianceFourSMMemComputeXB10Base extends Config(
  new WithPartitionBase ++
  new RadianceFourSMMemComputeXB10Config)

// Compute side (all four SMs). Build recipe xb10_radiance_4sm_memcompute_sms.
class RadianceFourSMMemComputeXB10Partition0 extends Config(
  new WithPartitionIndex(0) ++
  new RadianceFourSMMemComputeXB10Config)
