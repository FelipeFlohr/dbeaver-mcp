package dev.felipeflohr.dbeavermcp.driver;

import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.List;

public final class ChildFirstClassLoader extends URLClassLoader {

    private static final List<String> PARENT_FIRST_PREFIXES = List.of(
            "java.",
            "javax.",
            "jdk.",
            "sun.",
            "groovy.",
            "org.codehaus.groovy.",
            "org.apache.groovy.",
            "dev.felipeflohr.dbpeek.api.",
            "dev.felipeflohr.dbeavermcp.dialect."
    );

    public ChildFirstClassLoader(String name, List<Path> jars, ClassLoader parent) {
        super(name, toUrls(jars), parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                loaded = isParentFirst(name) ? super.loadClass(name, false) : loadChildFirst(name);
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    @Override
    public URL getResource(String name) {
        URL own = findResource(name);
        return own != null ? own : super.getResource(name);
    }

    private Class<?> loadChildFirst(String name) throws ClassNotFoundException {
        try {
            return findClass(name);
        } catch (ClassNotFoundException notInTheJars) {
            return super.loadClass(name, false);
        }
    }

    private static boolean isParentFirst(String className) {
        return PARENT_FIRST_PREFIXES.stream().anyMatch(className::startsWith);
    }

    private static URL[] toUrls(List<Path> jars) {
        return jars.stream().map(ChildFirstClassLoader::toUrl).toArray(URL[]::new);
    }

    private static URL toUrl(Path jar) {
        try {
            return jar.toUri().toURL();
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException("not a valid jar path: " + jar, e);
        }
    }
}
