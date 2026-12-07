package waka.core.engine;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import weka.core.WekaPackageClassLoaderManager;
import weka.core.WekaPackageManager;

import waka.core.WakaPaths;

/**
 * Headless CLI entry point for {@code weka <fqcn> [args]} commands launched by
 * {@link TerminalRunner}.
 *
 * <p>Applies {@link WakaPaths#applyWekaHomeSystemProperty()}, loads installed Weka packages without
 * initializing Swing, resolves the target class via {@link WekaPackageClassLoaderManager}, and
 * invokes its {@code main(String[])} method directly instead of interactive {@code weka.Run}.
 */
public final class WekaCliMain {

    private WekaCliMain() {
    }

    public static void main(String[] args) {
        if (args == null || args.length == 0 || args[0] == null || args[0].isBlank()) {
            System.err.println("Usage: weka <fully-qualified-class-name> [options]");
            System.exit(2);
            return;
        }

        WakaPaths.applyWekaHomeSystemProperty();
        if (WakaPaths.isOfflineMode()) {
            System.setProperty("weka.packageManager.offline", "true");
        }
        loadInstalledPackagesQuietly();

        String className = args[0].trim();
        String[] forwardedArgs = Arrays.copyOfRange(args, 1, args.length);
        try {
            Class<?> targetClass = loadClass(className);
            Method mainMethod = targetClass.getMethod("main", String[].class);
            if (!Modifier.isStatic(mainMethod.getModifiers())) {
                System.err.println("Method main(String[]) on " + className + " is not static");
                System.exit(1);
                return;
            }
            mainMethod.invoke(null, (Object) forwardedArgs);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            String message = cause.getMessage();
            System.err.println(message == null || message.isBlank() ? cause.toString() : message);
            cause.printStackTrace(System.err);
            System.exit(1);
        } catch (Throwable ex) {
            String message = ex.getMessage();
            System.err.println(message == null || message.isBlank() ? ex.toString() : message);
            System.exit(1);
        }
    }

    private static void loadInstalledPackagesQuietly() {
        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream quiet = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
            System.setOut(quiet);
            System.setErr(quiet);
            WekaPackageManager.loadPackages(false, false, false);
        } finally {
            System.setOut(origOut);
            System.setErr(origErr);
        }
    }

    private static Class<?> loadClass(String className) throws ClassNotFoundException {
        try {
            return WekaPackageClassLoaderManager.forName(className);
        } catch (ClassNotFoundException | LinkageError ex) {
            return Class.forName(className);
        }
    }
}
