package io.github.tissyboxc.adtmanagement.template;

import java.util.List;

public record TemplateValidationReport(
        List<String> errors,
        List<String> warnings
) {
    public TemplateValidationReport {
        errors = errors == null ? List.of() : List.copyOf(errors);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public boolean isValid() {
        return errors.isEmpty();
    }

    public String summary() {
        if (isValid() && warnings.isEmpty()) {
            return "OK";
        }
        StringBuilder builder = new StringBuilder();
        if (!errors.isEmpty()) {
            builder.append("ERRORS: ").append(String.join(" | ", errors));
        }
        if (!warnings.isEmpty()) {
            if (!builder.isEmpty()) {
                builder.append(" ; ");
            }
            builder.append("WARNINGS: ").append(String.join(" | ", warnings));
        }
        return builder.toString();
    }
}
