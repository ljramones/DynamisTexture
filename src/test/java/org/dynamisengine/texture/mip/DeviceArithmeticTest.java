package org.dynamisengine.texture.mip;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.Instruction;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeviceArithmeticTest {
  private static final class FloatingCanary {
    static double convert(long input) {
      return input * 1.125;
    }
  }

  @Test void checkedWidthAssertionsAreEnabled() {
    for (Class<?> kernel : List.of(IntegerPixels.class, IntegerFilter.class, IntegerCoverage.class)) {
      assertTrue(kernel.desiredAssertionStatus(), "Enable Java assertions for " + kernel.getName());
    }
  }

  @Test void perTexelClassesContainOnlyIntegerInstructions() throws IOException {
    assertFalse(floatingInstructions(FloatingCanary.class).isEmpty());
    for (Class<?> kernel : List.of(IntegerPixels.class, IntegerFilter.class, IntegerCoverage.class,
        MipGenerator.class, Quantize.class)) {
      assertEquals(List.of(), floatingInstructions(kernel), kernel.getName());
    }
  }

  private static List<String> floatingInstructions(Class<?> owner) throws IOException {
    var findings = new ArrayList<String>();
    try (var input = owner.getResourceAsStream("/" + owner.getName().replace('.', '/') + ".class")) {
      var model = ClassFile.of().parse(input.readAllBytes());
      for (var method : model.methods()) {
        if (method.code().isEmpty()) continue;
        for (var element : method.code().get()) {
          if (element instanceof Instruction i && usesFloat(i)) {
            findings.add(method.methodName().stringValue() + " " + i.opcode());
          }
        }
      }
    }
    return findings;
  }

  private static boolean usesFloat(Instruction i) {
    String op = i.opcode().name();
    if (op.startsWith("F") || op.startsWith("D") && !op.startsWith("DUP")
        || op.endsWith("2F") || op.endsWith("2D")) return true;
    return switch (i) {
      case ConstantInstruction c -> floating(c.typeKind());
      case NewPrimitiveArrayInstruction a -> floating(a.typeKind());
      case InvokeInstruction call -> floatingDescriptor(call.type().stringValue());
      case InvokeDynamicInstruction call -> floatingDescriptor(call.type().stringValue());
      case FieldInstruction field -> floatingDescriptor(field.type().stringValue());
      default -> false;
    };
  }

  private static boolean floating(TypeKind kind) {
    return kind == TypeKind.FLOAT || kind == TypeKind.DOUBLE;
  }

  private static boolean floatingDescriptor(String descriptor) {
    String primitives = descriptor.replaceAll("L[^;]*;", "");
    return primitives.indexOf('F') >= 0 || primitives.indexOf('D') >= 0;
  }
}
