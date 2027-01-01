package dev.apoc.fx;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * No shader may name a function, variable or parameter after a GLSL built-in function or a reserved word. A lenient
 * driver lets it pass; a strict one (AMD, Intel) fails to compile it, and since NeoForge compiles every shader at
 * start-up, players cannot get into the game at all.
 */
class ShaderNamesTest {
    private static final Set<String> FORBIDDEN = Set.of(
            // built-in functions
            "radians", "degrees", "sin", "cos", "tan", "asin", "acos", "atan", "sinh", "cosh", "tanh", "pow", "exp", "log",
            "exp2", "log2", "sqrt", "inversesqrt", "abs", "sign", "floor", "trunc", "round", "roundEven", "ceil", "fract",
            "mod", "modf", "min", "max", "clamp", "mix", "step", "smoothstep", "isnan", "isinf", "length", "distance", "dot",
            "cross", "normalize", "faceforward", "reflect", "refract", "matrixCompMult", "outerProduct", "transpose",
            "determinant", "inverse", "lessThan", "greaterThan", "equal", "notEqual", "any", "all", "not", "texture",
            "textureSize", "texelFetch", "textureLod", "textureGrad", "textureOffset", "texture2D", "dFdx", "dFdy", "fwidth",
            "noise1", "noise2", "noise3", "noise4", "emit", "barrier",
            // reserved words and keywords of later versions
            "active", "filter", "input", "output", "common", "partition", "sample", "buffer", "shared", "resource",
            "attribute", "varying", "precision", "superp", "asm", "class", "union", "enum", "typedef", "template", "this",
            "goto", "inline", "noinline", "volatile", "public", "static", "extern", "external", "interface", "long", "short",
            "half", "fixed", "unsigned", "namespace", "using", "cast", "subroutine", "patch", "coherent", "restrict",
            "readonly", "writeonly", "atomic_uint", "invariant", "precise");

    /** A declaration: a type, then the name being declared (a function, a variable, a parameter). */
    private static final Pattern DECLARATION = Pattern.compile(
            "\\b(?:void|bool|int|uint|float|double|[biud]?vec[234]|mat[234](?:x[234])?|sampler\\w*)\\s+(\\w+)");

    @Test
    void shadersAvoidBuiltInNames() throws IOException {
        // Of every mod in this repository: some draw with programs of their own over this one's.
        Path assets = Path.of(System.getProperty("apoc.resources", "src/main/resources")).toAbsolutePath().getParent().getParent().getParent().getParent();
        List<Path> shaders = new ArrayList<>();
        try (Stream<Path> mods = Files.list(assets)) {
            for (Path mod : mods.map(mod -> mod.resolve("src/main/resources/assets")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> files = Files.walk(mod)) {
                    files.filter(p -> p.toString().matches(".*\\.(vsh|fsh|glsl)$")).forEach(shaders::add);
                }
            }
        }
        assertTrue(!shaders.isEmpty(), "no shaders found under " + assets.toAbsolutePath());
        List<String> problems = new ArrayList<>();
        for (Path shader : shaders) {
            List<String> lines = Files.readAllLines(shader);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).replaceAll("//.*", "");
                Matcher m = DECLARATION.matcher(line);
                while (m.find()) {
                    if (FORBIDDEN.contains(m.group(1))) problems.add(shader.getFileName() + ":" + (i + 1) + " declares " + m.group(1));
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }
}
