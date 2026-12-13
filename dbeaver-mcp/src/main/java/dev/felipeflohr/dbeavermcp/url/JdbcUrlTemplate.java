package dev.felipeflohr.dbeavermcp.url;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class JdbcUrlTemplate {

    private static final Pattern VARIABLE = Pattern.compile("\\{(\\w+)}");
    private static final char OPTIONAL_START = '[';
    private static final char OPTIONAL_END = ']';

    private JdbcUrlTemplate() {
    }

    public static String expand(String template, Map<String, String> variables) {
        StringBuilder url = new StringBuilder();
        int position = 0;
        while (position < template.length()) {
            int optionalStart = template.indexOf(OPTIONAL_START, position);
            if (optionalStart < 0) {
                url.append(required(template.substring(position), variables, template));
                break;
            }
            int optionalEnd = template.indexOf(OPTIONAL_END, optionalStart);
            if (optionalEnd < 0) {
                throw new IllegalArgumentException("URL template " + template + " has an unterminated [ section");
            }
            url.append(required(template.substring(position, optionalStart), variables, template));
            url.append(optional(template.substring(optionalStart + 1, optionalEnd), variables));
            position = optionalEnd + 1;
        }
        return url.toString();
    }

    private static String required(String part, Map<String, String> variables, String template) {
        Optional<String> missing = firstMissing(part, variables);
        if (missing.isPresent()) {
            throw new IllegalArgumentException("URL template " + template + " needs {" + missing.get() + "}, which the connection does not set");
        }
        return substitute(part, variables);
    }

    private static String optional(String section, Map<String, String> variables) {
        return firstMissing(section, variables).isPresent() ? "" : substitute(section, variables);
    }

    private static Optional<String> firstMissing(String part, Map<String, String> variables) {
        Matcher matcher = VARIABLE.matcher(part);
        while (matcher.find()) {
            String value = variables.get(matcher.group(1));
            if (value == null || value.isBlank()) {
                return Optional.of(matcher.group(1));
            }
        }
        return Optional.empty();
    }

    private static String substitute(String part, Map<String, String> variables) {
        return VARIABLE.matcher(part).replaceAll(match -> Matcher.quoteReplacement(variables.get(match.group(1))));
    }
}
