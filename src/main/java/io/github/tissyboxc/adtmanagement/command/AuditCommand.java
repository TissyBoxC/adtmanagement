package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.tissyboxc.adtmanagement.gui.GuiAuditLog;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

final class AuditCommand {
    private static final int DEFAULT_LIMIT = 20;
    /**
     * Records kept before the "omitted" line. The command always sends one
     * header line and one omission line, so 18 records keep the total at 20
     * chat lines: {@code header + 18 + omitted = 20}.
     */
    private static final int MAX_CHAT_LINES = 18;

    LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("audit")
                .executes(context -> tail(context.getSource(), DEFAULT_LIMIT))
                .then(Commands.literal("tail")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 500))
                                .executes(context -> tail(
                                        context.getSource(),
                                        IntegerArgumentType.getInteger(context, "count")))));
    }

    private int tail(CommandSourceStack source, int count) {
        GuiAuditLog audit = new GuiAuditLog(source.getServer());
        List<GuiAuditLog.AuditEntry> entries = audit.recent(count);
        if (entries.isEmpty()) {
            return CommandSupport.success(source, "adt.ok.audit_empty",
                    "没有审计记录", "No audit records");
        }
        List<String> all = entries.stream()
                .map(entry -> entry.time()
                        + " | " + (entry.ok() ? "OK" : "FAIL")
                        + " | " + entry.actor()
                        + " | " + entry.action()
                        + " | " + entry.target()
                        + " | " + entry.message())
                .toList();
        // Chat output is capped: a large tail is truncated instead of flooding the client.
        List<String> lines = chatBody(all, MAX_CHAT_LINES);
        return CommandSupport.success(source, "adt.ok.audit_tail",
                "最近 " + entries.size() + " 条审计记录",
                "Latest " + entries.size() + " audit records", lines);
    }

    /**
     * Truncates a record list to the chat budget, appending one omission notice
     * when anything was dropped.
     */
    static List<String> chatBody(List<String> all, int maxRecords) {
        if (all.size() <= maxRecords) {
            return List.copyOf(all);
        }
        List<String> lines = new java.util.ArrayList<>(all.subList(0, maxRecords));
        lines.add("… 其余 " + (all.size() - maxRecords)
                + " 条已省略；用更小的 count 或查看审计页 / omitted, use a smaller count");
        return List.copyOf(lines);
    }

    /**
     * Total chat lines a tail of {@code entries} records produces, including
     * the header line sent by {@link CommandSupport#success}.
     */
    static int chatLines(int entries, int maxRecords) {
        int shown = Math.min(Math.max(0, entries), maxRecords);
        return 1 + shown + (entries > maxRecords ? 1 : 0);
    }
}
