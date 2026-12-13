package dev.felipeflohr.dbeavermcp;

import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.List;

@QuarkusMain
public class Main implements QuarkusApplication {

    private static final Logger LOG = Logger.getLogger(Main.class);
    private static final String SETTING_PREFIX = "--dbeavermcp.";
    private static final char ASSIGNMENT = '=';

    public static void main(String... args) {
        List<String> unknown = applyArguments(args);
        if (!unknown.isEmpty()) {
            LOG.warnf("Ignoring unknown arguments: %s", unknown);
        }
        Quarkus.run(Main.class, args);
    }

    static List<String> applyArguments(String[] args) {
        List<String> unknown = new ArrayList<>();
        for (String argument : args) {
            if (!applySetting(argument)) {
                unknown.add(argument);
            }
        }
        return unknown;
    }

    private static boolean applySetting(String argument) {
        int assignment = argument.indexOf(ASSIGNMENT);
        if (!argument.startsWith(SETTING_PREFIX) || assignment < 0) {
            return false;
        }
        System.setProperty(argument.substring(2, assignment), argument.substring(assignment + 1));
        return true;
    }

    @Override
    public int run(String... args) {
        Quarkus.waitForExit();
        return 0;
    }
}
