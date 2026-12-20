package dev.silverwall.programmablerobot.flow.registry;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Typed parameter schema for a node. Values stay serialized as strings in the
 * graph so versions can migrate without depending on editor widget classes.
 */
public record FlowParameterDefinition(
        String id,
        String label,
        FlowParameterType type,
        boolean required,
        String defaultValue,
        String description,
        Double minimum,
        Double maximum,
        List<String> options
) {
    public FlowParameterDefinition {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Parameter id cannot be blank");
        if (label == null || label.isBlank()) throw new IllegalArgumentException("Parameter label cannot be blank");
        if (type == null) throw new IllegalArgumentException("Parameter type cannot be null");
        defaultValue = defaultValue == null ? "" : defaultValue;
        description = description == null ? "" : description;
        options = options == null ? List.of() : List.copyOf(options);
        if (minimum != null && maximum != null && minimum > maximum) {
            throw new IllegalArgumentException("Parameter minimum cannot exceed maximum");
        }
        if ((minimum != null || maximum != null)
                && type != FlowParameterType.NUMBER
                && type != FlowParameterType.INTEGER
                && type != FlowParameterType.DURATION_SECONDS) {
            throw new IllegalArgumentException("Only numeric parameters can define minimum or maximum");
        }
        if (type == FlowParameterType.ENUM || type == FlowParameterType.DIRECTION) {
            if (options.isEmpty()) throw new IllegalArgumentException("Enum and direction parameters need options");
            if (options.stream().anyMatch(option -> option == null || option.isBlank())) {
                throw new IllegalArgumentException("Parameter options cannot be blank");
            }
            if (!defaultValue.isBlank() && !options.contains(defaultValue)) {
                throw new IllegalArgumentException("Default value must be one of the declared options");
            }
        } else if (!options.isEmpty()) {
            throw new IllegalArgumentException("Only enum and direction parameters can define options");
        }

        Optional<String> defaultError = validateValue(type, defaultValue, required, minimum, maximum, options);
        if (defaultError.isPresent()) {
            throw new IllegalArgumentException("Invalid default for parameter '" + id + "': " + defaultError.get());
        }
    }

    public static FlowParameterDefinition string(String id, String label, boolean required,
                                                 String defaultValue, String description) {
        return of(id, label, FlowParameterType.STRING, required, defaultValue, description);
    }

    public static FlowParameterDefinition number(String id, String label, boolean required,
                                                 String defaultValue, Double minimum, Double maximum,
                                                 String description) {
        return new FlowParameterDefinition(id, label, FlowParameterType.NUMBER, required, defaultValue,
                description, minimum, maximum, List.of());
    }

    public static FlowParameterDefinition integer(String id, String label, boolean required,
                                                  String defaultValue, Double minimum, Double maximum,
                                                  String description) {
        return new FlowParameterDefinition(id, label, FlowParameterType.INTEGER, required, defaultValue,
                description, minimum, maximum, List.of());
    }

    public static FlowParameterDefinition duration(String id, String label, boolean required,
                                                   String defaultValue, Double minimum, Double maximum,
                                                   String description) {
        return new FlowParameterDefinition(id, label, FlowParameterType.DURATION_SECONDS, required,
                defaultValue, description, minimum, maximum, List.of());
    }

    public static FlowParameterDefinition bool(String id, String label, boolean required,
                                               String defaultValue, String description) {
        return of(id, label, FlowParameterType.BOOLEAN, required, defaultValue, description);
    }

    public static FlowParameterDefinition enumeration(String id, String label, boolean required,
                                                       String defaultValue, List<String> options,
                                                       String description) {
        return new FlowParameterDefinition(id, label, FlowParameterType.ENUM, required, defaultValue,
                description, null, null, options);
    }

    public static FlowParameterDefinition direction(String id, String label, boolean required,
                                                    String defaultValue, List<String> options,
                                                    String description) {
        return new FlowParameterDefinition(id, label, FlowParameterType.DIRECTION, required, defaultValue,
                description, null, null, options);
    }

    public static FlowParameterDefinition itemId(String id, String label, boolean required,
                                                 String defaultValue, String description) {
        return of(id, label, FlowParameterType.ITEM_ID, required, defaultValue, description);
    }

    public static FlowParameterDefinition blockId(String id, String label, boolean required,
                                                  String defaultValue, String description) {
        return of(id, label, FlowParameterType.BLOCK_ID, required, defaultValue, description);
    }

    public static FlowParameterDefinition position(String id, String label, boolean required,
                                                   String defaultValue, String description) {
        return of(id, label, FlowParameterType.POSITION, required, defaultValue, description);
    }

    private static FlowParameterDefinition of(String id, String label, FlowParameterType type,
                                              boolean required, String defaultValue, String description) {
        return new FlowParameterDefinition(id, label, type, required, defaultValue, description,
                null, null, List.of());
    }

    /** Empty means valid; the returned text is suitable for a validator diagnostic. */
    public Optional<String> validationError(String rawValue) {
        return validateValue(type, rawValue == null ? "" : rawValue, required, minimum, maximum, options);
    }

    public boolean isValid(String rawValue) {
        return validationError(rawValue).isEmpty();
    }

    private static Optional<String> validateValue(FlowParameterType type, String value, boolean required,
                                                   Double minimum, Double maximum, List<String> options) {
        String normalized = value == null ? "" : value.trim();
        if (required && normalized.isEmpty()) return Optional.of("a value is required");
        if (normalized.isEmpty()) return Optional.empty();

        try {
            return switch (type) {
                case STRING -> Optional.empty();
                case BOOLEAN -> normalized.equalsIgnoreCase("true") || normalized.equalsIgnoreCase("false")
                        ? Optional.empty() : Optional.of("expected true or false");
                case ENUM, DIRECTION -> options.contains(normalized)
                        ? Optional.empty() : Optional.of("expected one of: " + String.join(", ", options));
                case NUMBER, DURATION_SECONDS -> validateNumber(Double.parseDouble(normalized), minimum, maximum);
                case INTEGER -> validateInteger(Long.parseLong(normalized), minimum, maximum);
                case ITEM_ID, BLOCK_ID -> normalized.matches("[a-z0-9_.-]+(:[a-z0-9/._-]+)?")
                        ? Optional.empty() : Optional.of("expected a namespaced resource identifier");
                case POSITION -> validatePosition(normalized);
            };
        } catch (NumberFormatException exception) {
            return Optional.of(switch (type) {
                case INTEGER -> "expected an integer";
                case NUMBER, DURATION_SECONDS -> "expected a number";
                default -> "invalid value";
            });
        }
    }

    private static Optional<String> validateNumber(double value, Double minimum, Double maximum) {
        if (!Double.isFinite(value)) return Optional.of("number must be finite");
        if (minimum != null && value < minimum) return Optional.of("value must be at least " + minimum);
        if (maximum != null && value > maximum) return Optional.of("value must be at most " + maximum);
        return Optional.empty();
    }

    private static Optional<String> validateInteger(long value, Double minimum, Double maximum) {
        if (minimum != null && value < minimum) return Optional.of("value must be at least " + minimum.longValue());
        if (maximum != null && value > maximum) return Optional.of("value must be at most " + maximum.longValue());
        return Optional.empty();
    }

    private static Optional<String> validatePosition(String value) {
        String[] coordinates = value.split(",", -1);
        if (coordinates.length != 3) return Optional.of("expected three comma-separated coordinates");
        for (String coordinate : coordinates) {
            try {
                double parsed = Double.parseDouble(coordinate.trim());
                if (!Double.isFinite(parsed)) return Optional.of("coordinates must be finite numbers");
            } catch (NumberFormatException exception) {
                return Optional.of("coordinates must be numbers");
            }
        }
        return Optional.empty();
    }
}
