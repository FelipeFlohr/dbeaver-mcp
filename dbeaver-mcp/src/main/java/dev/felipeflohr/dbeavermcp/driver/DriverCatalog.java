package dev.felipeflohr.dbeavermcp.driver;

import dev.felipeflohr.dbeaverconfig.DBeaverDriver;
import dev.felipeflohr.dbeaverconfig.DBeaverDriverImpl;
import dev.felipeflohr.dbeaverconfig.DBeaverInstallation;
import dev.felipeflohr.dbeaverconfig.DBeaverInstallationImpl;
import dev.felipeflohr.dbeaverconfig.data.config.DBeaverDriverConfig;
import dev.felipeflohr.dbeaverconfig.data.driver.DBeaverDrivers;
import dev.felipeflohr.dbeaverconfig.exception.DBeaverConfigException;
import dev.felipeflohr.dbeavermcp.config.McpSettings;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Optional;

@ApplicationScoped
public class DriverCatalog {

    private static final Logger LOG = Logger.getLogger(DriverCatalog.class);

    private final DBeaverDriver downloadedDrivers = new DBeaverDriverImpl();
    private final DBeaverInstallation installation = new DBeaverInstallationImpl();
    private final DBeaverDriverConfig config;
    private final Optional<Path> home;
    private volatile DBeaverDrivers builtInDrivers;

    @Inject
    public DriverCatalog(McpSettings settings) {
        this(defaultConfig(settings), settings.dbeaver().home().or(DriverCatalog::detectInstallation));
    }

    public DriverCatalog(Path driversFile, Path driversHome, Optional<Path> home) {
        this(new DBeaverDriverConfig(driversFile, driversHome), home);
    }

    private DriverCatalog(DBeaverDriverConfig config, Optional<Path> home) {
        config.setDbeaverHomePath(home.orElse(null));
        this.config = config;
        this.home = home;
    }

    public DBeaverDrivers drivers() {
        return builtInDrivers().mergedWith(downloadedDrivers());
    }

    private DBeaverDrivers downloadedDrivers() {
        try {
            return downloadedDrivers.getDrivers(config);
        } catch (DBeaverConfigException e) {
            LOG.warnf("Cannot read the DBeaver drivers file %s: %s", config.getDriversFilePath(), e.getMessage());
            return emptyDrivers();
        }
    }

    private DBeaverDrivers builtInDrivers() {
        DBeaverDrivers drivers = builtInDrivers;
        if (drivers == null) {
            drivers = readBuiltInDrivers();
            builtInDrivers = drivers;
        }
        return drivers;
    }

    private DBeaverDrivers readBuiltInDrivers() {
        if (home.isEmpty()) {
            LOG.warn("DBeaver installation not found: driver classes come only from the DBeaver drivers file");
            return emptyDrivers();
        }
        try {
            return installation.getBuiltInDrivers(home.get());
        } catch (DBeaverConfigException e) {
            LOG.warnf("Cannot read the built-in drivers of the DBeaver installation %s: %s", home.get(), e.getMessage());
            return emptyDrivers();
        }
    }

    private static Optional<Path> detectInstallation() {
        return new DBeaverInstallationImpl().findInstallation();
    }

    private static DBeaverDriverConfig defaultConfig(McpSettings settings) {
        DBeaverDriverConfig config = DBeaverDriverConfig.ofDefault();
        config.setDriversFilePath(DriversFileLocation.resolve(
                settings.dbeaver().driversFile(),
                settings.dbeaver().workspaceDir(),
                config.getDriversFilePath()
        ));
        settings.dbeaver().driversHome().ifPresent(config::setDriversHomePath);
        return config;
    }

    private static DBeaverDrivers emptyDrivers() {
        return new DBeaverDrivers(new LinkedHashMap<>());
    }
}
