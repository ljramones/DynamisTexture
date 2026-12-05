package org.dynamisengine.texture;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleBoundaryTest {
  private static void check(Path descriptor) throws Exception {
    try (var input = Files.newInputStream(descriptor)) {
      var module = ModuleDescriptor.read(input);
      assertEquals("org.dynamisengine.texture", module.name());
      assertEquals(Set.of("java.base"), module.requires().stream()
          .map(ModuleDescriptor.Requires::name).collect(Collectors.toSet()));
    }
  }

  @Test void requiresOnlyJavaBase() throws Exception {
    check(Path.of("target/classes/module-info.class"));
  }

  @Test void rejectsDesktopDependency(@TempDir Path dir) throws Exception {
    var file = Files.writeString(dir.resolve("module-info.java"),
        "module org.dynamisengine.texture { requires java.desktop; }");
    assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, file.toString()));
    assertThrows(AssertionError.class, () -> check(dir.resolve("module-info.class")));
  }
}
