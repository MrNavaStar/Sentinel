package me.mrnavastar.sentinel;

import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

public class Sentinel {

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.out.println("Usage: java -jar sentinel.jar <path-to-jar> <jar-args>");
            System.exit(1);
        }

        InputStream stdin = System.in;
        AtomicBoolean shuttingDown = new AtomicBoolean();
        PipedOutputStream stdinProxy = new PipedOutputStream();
        System.setIn(new PipedInputStream(stdinProxy));

        startProcess(args[0], Arrays.copyOfRange(args, 1, args.length));

        new Thread(() -> {
            while (!shuttingDown.get()) {
                try {
                    int numBytes = stdin.available();
                    byte[] bytes = new byte[numBytes];
                    stdin.read(bytes, 0, numBytes);
                    stdinProxy.write(bytes, 0, numBytes);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }
        }).start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                stdinProxy.write("stop\n".getBytes(), 0, 5);
                shuttingDown.set(true);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    private static void startProcess(String fileName, String[] processArgs) {
        File jarFile = new File(fileName);
        if (!jarFile.exists()) {
            System.err.println("File not found: " + jarFile.getAbsolutePath());
            System.exit(1);
        }

        try (JarFile jar = new JarFile(jarFile)) {
            Manifest manifest = jar.getManifest();
            if (manifest == null) {
                System.err.println("No manifest found in JAR.");
                System.exit(1);
            }

            String mainClass = manifest.getMainAttributes().getValue("Main-Class");

            try {
                URLClassLoader process = new URLClassLoader(new URL[] {jarFile.toURI().toURL()}, Sentinel.class.getClassLoader());
                Class<?> classToLoad = Class.forName(mainClass, true, process);
                classToLoad.getDeclaredMethod("main", String[].class).invoke(classToLoad.newInstance(), (Object) processArgs);
            } catch (ClassNotFoundException e) {
                System.err.println("Main Class: " + mainClass + " not found in JAR: " + jarFile);
            }
        } catch (IOException  | NoSuchMethodException | InstantiationException | IllegalAccessException | InvocationTargetException e) {
            System.err.println("Failed to load JAR: " + e.getMessage());
            System.exit(1);
        }
    }
}