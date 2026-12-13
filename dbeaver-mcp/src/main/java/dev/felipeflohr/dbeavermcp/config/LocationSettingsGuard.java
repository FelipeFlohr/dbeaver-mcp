package dev.felipeflohr.dbeavermcp.config;

import io.smallrye.config.ConfigSourceInterceptor;
import io.smallrye.config.ConfigSourceInterceptorContext;
import io.smallrye.config.ConfigValue;

import java.util.Set;

public class LocationSettingsGuard implements ConfigSourceInterceptor {

    private static final int ENVIRONMENT_ORDINAL = 300;
    private static final Set<String> LOCATION_SETTINGS = Set.of(
            "dbeavermcp.install-dir",
            "dbeavermcp.dbeaver.workspace-dir",
            "dbeavermcp.dbeaver.drivers-file",
            "dbeavermcp.dbeaver.drivers-home",
            "dbeavermcp.dbeaver.home"
    );

    @Override
    public ConfigValue getValue(ConfigSourceInterceptorContext context, String name) {
        ConfigValue value = context.proceed(name);
        if (value != null && LOCATION_SETTINGS.contains(name) && !comesFromTheEnvironment(value)) {
            return null;
        }
        return value;
    }

    private static boolean comesFromTheEnvironment(ConfigValue value) {
        return value.getConfigSourceOrdinal() >= ENVIRONMENT_ORDINAL;
    }
}
