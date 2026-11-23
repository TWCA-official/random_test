package rndtest;

import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Compiles a .java source file at run time and exposes its
 *
 *     String genRandom()
 *
 * method as an RndGenerator. The class needs no interface and no particular name or package;
 * the method may have any visibility and may be static. A non-static method requires a
 * no-argument constructor.
 */
public final class JavaFileGenerator implements RndGenerator {
    private final Method method;
    private final Object target;
    private final String description;
    private final URL[] urls;
    private final String className;

    /**
     * Wrapped around a source file that contains only the method (and any fields or helper methods
     * it needs), without a class declaration. It only adds imports. Everything is on one line so
     * that compiler messages keep the line numbers of the snippet.
     */
    static final String IMPORTS = "java.math, java.util, java.text, java.security, java.nio, java.time";
    private static final String HARNESS_HEAD =
            "import java.math.*; import java.util.*; import java.text.*; import java.security.*; "
            + "import java.nio.*; import java.time.*; "
            + "public class RandomUnderTest { ";

    private static boolean isBareMethod(String code) {
        String stripped = code.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ")
                .replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"");
        return !java.util.regex.Pattern.compile("\\b(class|interface|enum|record)\\s+\\w+").matcher(stripped).find();
    }

    public JavaFileGenerator(Path source, String extraClasspath) throws Exception {
        if (!Files.isRegularFile(source)) {
            throw new IllegalArgumentException(I18n.t("source file not found: ", "找不到原始檔：") + source);
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException(I18n.t("no Java compiler found; run this tool with a JDK, not a JRE", "找不到 Java 編譯器，請用 JDK（不是 JRE）執行本工具"));
        }
        Path outDir = Files.createTempDirectory("rndtest-classes");
        outDir.toFile().deleteOnExit();

        Path original = source;
        String code = Files.readString(source, java.nio.charset.StandardCharsets.UTF_8);
        if (code.startsWith("\uFEFF")) {
            code = code.substring(1);
        }
        boolean wrapped = isBareMethod(code);
        if (wrapped) {
            Path srcDir = Files.createTempDirectory("rndtest-src");
            source = srcDir.resolve("RandomUnderTest.java");
            Files.writeString(source, HARNESS_HEAD + code + "\n}\n", java.nio.charset.StandardCharsets.UTF_8);
        }

        String classpath = System.getProperty("java.class.path");
        if (extraClasspath != null && !extraClasspath.isBlank()) {
            classpath = classpath + java.io.File.pathSeparator + extraClasspath;
        }
        StringWriter messages = new StringWriter();
        int rc = compiler.run(null, new WriterStream(messages), new WriterStream(messages),
                "-encoding", "UTF-8", "-nowarn", "-cp", classpath, "-d", outDir.toString(), source.toString());
        if (rc != 0) {
            throw new IllegalArgumentException(I18n.t("cannot compile ", "無法編譯 ") + original
                    + (wrapped ? I18n.t(" (method-only file wrapped in the built-in class; line numbers refer to the original file)", "（只有方法本體的檔案，已包進內建外殼；行號對應原檔案）") : "")
                    + ":\n" + messages.toString().replace(source.toString(), original.getFileName().toString()));
        }

        List<URL> urls = new ArrayList<>();
        urls.add(outDir.toUri().toURL());
        if (extraClasspath != null && !extraClasspath.isBlank()) {
            for (String entry : extraClasspath.split(java.io.File.pathSeparator)) {
                if (!entry.isBlank()) {
                    urls.add(Path.of(entry).toUri().toURL());
                }
            }
        }
        this.urls = urls.toArray(new URL[0]);
        this.className = findClass(this.urls, outDir, original);
        Object[] loaded = load(this.urls, this.className);
        this.method = (Method) loaded[0];
        this.target = loaded[1];
        this.description = wrapped
                ? original + I18n.t("\n             method only, wrapped in the built-in class (imports ", "\n             只有方法本體，已包進內建外殼（自動 import ") + IMPORTS + I18n.t(")", "）")
                : original + " (" + className + ".genRandom)";
    }

    /** A new instance with the class loaded again by a new class loader, so that static fields start over. */
    private JavaFileGenerator(JavaFileGenerator from) throws Exception {
        this.urls = from.urls;
        this.className = from.className;
        this.description = from.description;
        Object[] loaded = load(urls, className);
        this.method = (Method) loaded[0];
        this.target = loaded[1];
    }

    /** As if the program were started again: the class is reloaded and a new instance created. */
    public JavaFileGenerator fresh() {
        try {
            return new JavaFileGenerator(this);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String findClass(URL[] urls, Path outDir, Path original) throws Exception {
        URLClassLoader loader = new URLClassLoader(urls, JavaFileGenerator.class.getClassLoader());
        for (String className : classNames(outDir)) {
            Class<?> c = Class.forName(className, false, loader);
            for (Method m : c.getDeclaredMethods()) {
                if (isTarget(m)) {
                    return className;
                }
            }
        }
        throw new IllegalArgumentException(original + I18n.t(" has no method 'String genRandom()'", " 中找不到方法 'String genRandom()'"));
    }

    private static boolean isTarget(Method m) {
        return m.getName().equals("genRandom") && m.getParameterCount() == 0 && m.getReturnType() == String.class;
    }

    /** Loads the class with a new class loader; returns {method, target}. */
    private static Object[] load(URL[] urls, String className) throws Exception {
        URLClassLoader loader = new URLClassLoader(urls, JavaFileGenerator.class.getClassLoader());
        Class<?> c = Class.forName(className, true, loader);
        Method found = null;
        for (Method m : c.getDeclaredMethods()) {
            if (isTarget(m)) {
                found = m;
                break;
            }
        }
        found.setAccessible(true);
        if (Modifier.isStatic(found.getModifiers())) {
            return new Object[] {found, null};
        }
        Constructor<?> ctor;
        try {
            ctor = c.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(c.getName()
                    + I18n.t(" needs a no-argument constructor (or make genRandom static)", " 需要無參數建構子（或把 genRandom 改成 static）"));
        }
        ctor.setAccessible(true);
        return new Object[] {found, ctor.newInstance()};
    }

    private static List<String> classNames(Path outDir) throws IOException {
        try (Stream<Path> walk = Files.walk(outDir)) {
            return walk.filter(p -> p.toString().endsWith(".class"))
                    .map(p -> outDir.relativize(p).toString())
                    .map(s -> s.substring(0, s.length() - ".class".length()).replace('\\', '.').replace('/', '.'))
                    .sorted()
                    .toList();
        }
    }

    public String description() {
        return description;
    }

    @Override
    public String genRandom() throws Exception {
        try {
            return (String) method.invoke(target);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception ex) {
                throw ex;
            }
            throw e;
        }
    }

    /** Adapts a Writer to the OutputStream the compiler API expects. */
    private static final class WriterStream extends java.io.OutputStream {
        private final java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        private final StringWriter target;

        WriterStream(StringWriter target) {
            this.target = target;
        }

        @Override
        public void write(int b) {
            buf.write(b);
        }

        @Override
        public void flush() {
            target.write(buf.toString(java.nio.charset.StandardCharsets.UTF_8));
            buf.reset();
        }

        @Override
        public void close() {
            flush();
        }
    }
}
