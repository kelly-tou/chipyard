package chipyard.stage.phases

import circt.stage.{ChiselStage, CIRCTTargetAnnotation, CIRCTTarget}
import firrtl.options.PhaseManager.PhaseDependency
import firrtl.options.{Shell}
import firrtl.options.Viewer.view
import firrtl.{AnnotationSeq}
import firrtl.stage.{FirrtlCircuitAnnotation}
import firrtl.options.{Phase, PhaseManager, Shell, Stage, StageError, StageMain, Dependency, StageOptions}
import chipyard.stage._

final class LegacyFirrtl2Emission extends Phase with PreservesAll with HasChipyardStageUtils {
  override val prerequisites = Seq(Dependency[chipyard.stage.ChipyardChiselStage])

  override def transform(annotations: AnnotationSeq): AnnotationSeq = {
    val targetDir = view[StageOptions](annotations).targetDir
    val fileName = s"${view[ChipyardOptions](annotations).longName.get}.sfc.fir"

    val annos = annotations.filterNot(_.isInstanceOf[firrtl.options.TargetDirAnnotation])

    val converted = firrtl2.bridge.ChiselBridge.annosToState(annos)
    // Stream the circuit to disk instead of serializing it into one String (ChirrtlEmitter):
    // the JVM caps a String at 2 GiB, which large designs (e.g. the 4-SM Radiance SoC, ~3.2 GB
    // of FIRRTL) exceed, dying with "Required array length ... is too large".
    val f = new java.io.File(targetDir, fileName)
    f.getParentFile.mkdirs()
    val w = new java.io.BufferedWriter(new java.io.FileWriter(f), 1 << 20)
    try {
      firrtl2.ir.Serializer.lazily(stripSourceLocators(converted.circuit)).foreach(w.write)
    } finally {
      w.close()
    }

    annotations
  }

  // Drop the `@[file line:col]` source locators from everything except stop / printf / assert
  // statements, whose locators FireSim's synthesized assertions and printfs report at runtime.
  // Locators are ~36% of the bytes of a large design (1.1 GB of the 4-SM Radiance SoC's 3.0 GB),
  // and the legacy SFC parser in Golden Gate (ANTLR) refuses inputs over 2 GiB.
  private def stripSourceLocators(circuit: firrtl2.ir.Circuit): firrtl2.ir.Circuit = {
    import firrtl2.ir._
    def stripStmt(s: Statement): Statement = s match {
      case _: Stop | _: Print | _: Verification => s
      case other => other.mapInfo(_ => NoInfo).mapStmt(stripStmt)
    }
    def stripModule(m: DefModule): DefModule =
      m.mapInfo(_ => NoInfo).mapPort(p => p.copy(info = NoInfo)).mapStmt(stripStmt)
    circuit.copy(info = NoInfo, modules = circuit.modules.map(stripModule))
  }
}
