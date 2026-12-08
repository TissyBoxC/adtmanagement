package io.github.tissyboxc.adtmanagement.command;

import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.gui.GuiAuditLog;
import java.util.ArrayList;
import java.util.List;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

/**
 * Shared command presentation and error conversion. All user-facing failures
 * keep a stable translation-style key plus Chinese and English text so the
 * dedicated console and in-game chat stay equally useful.
 */
final class CommandSupport {
    static final int WRITE_PERMISSION = 2;

    private CommandSupport() {
    }

    static int requireWrite(CommandSourceStack source) throws CommandSyntaxException {
        if (!source.hasPermission(WRITE_PERMISSION)) {
            throw error("adt.error.permission", "需要权限等级 2", "Requires permission level 2");
        }
        return WRITE_PERMISSION;
    }

    static CommandSyntaxException error(String key, String zh, String en) {
        return new SimpleCommandExceptionType(Component.literal(format(key, zh, en))).create();
    }

    static CommandSyntaxException serviceError(AdtResult<?> result) {
        String code = result.errorCode();
        String key = "adt.error." + (code == null || code.isBlank() ? "service" : code);
        String detail = result.errorMessage() == null ? "" : result.errorMessage();
        String zh;
        String en;
        switch (code == null ? "" : code) {
            case "invalid_id" -> {
                zh = "无效 ID，必须使用 namespace:path";
                en = "Invalid id; expected namespace:path";
            }
            case "template_not_found" -> {
                zh = "模板不存在";
                en = "Template does not exist";
            }
            case "not_found" -> {
                zh = "未找到目标";
                en = "Target was not found";
            }
            case "already_exists" -> {
                zh = "目标已存在";
                en = "Target already exists";
            }
            case "players_present" -> {
                zh = "维度内仍有玩家，无法删除";
                en = "Players are still inside the dimension";
            }
            case "invalid_template" -> {
                zh = "模板校验失败";
                en = "Template validation failed";
            }
            case "scan_busy" -> {
                zh = "已有扫描正在进行";
                en = "A registry scan is already running";
            }
            case "io_error", "write_failed", "json_error", "unsafe_path" -> {
                zh = "文件读写失败或路径不安全";
                en = "File operation failed or the path is unsafe";
            }
            case "server_not_ready" -> {
                zh = "服务器尚未就绪";
                en = "Server is not ready";
            }
            default -> {
                zh = "操作失败";
                en = "Operation failed";
            }
        }
        String suffix = detail.isBlank() ? "" : " (" + detail + ")";
        return new SimpleCommandExceptionType(Component.literal(
                format(key, zh, en) + suffix)).create();
    }

    static <T> T value(AdtResult<T> result) throws CommandSyntaxException {
        if (result.isFailure()) {
            throw serviceError(result);
        }
        return result.value();
    }

    static int success(CommandSourceStack source, String key, String zh, String en) {
        source.sendSuccess(() -> Component.literal(format(key, zh, en)), false);
        return 1;
    }

    static int success(CommandSourceStack source, String key, String zh, String en, List<String> lines) {
        source.sendSuccess(() -> Component.literal(format(key, zh, en)), false);
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return Math.max(1, lines.size());
    }

    static String format(String key, String zh, String en) {
        return "[" + key + "] " + zh + " / " + en;
    }

    static String idText(String id) {
        return id == null ? "" : id;
    }

    static List<String> limitedLines(List<String> lines, int maximum) {
        if (lines.size() <= maximum) {
            return lines;
        }
        List<String> result = new ArrayList<>(lines.subList(0, maximum));
        result.add("... (" + (lines.size() - maximum) + " more)");
        return result;
    }

    static void audit(
            CommandSourceStack source,
            String action,
            String target,
            boolean ok,
            String message
    ) {
        String actor = source.getEntity() instanceof ServerPlayer player
                ? player.getGameProfile().getName()
                : "console";
        new GuiAuditLog(source.getServer()).append(actor, action, target, ok, message);
    }

    static String id(CommandContext<CommandSourceStack> context, String name) {
        return ResourceLocationArgument.getId(context, name).toString();
    }

    record Page<T>(List<T> items, int page, int pages, int total) {
        static <T> Page<T> of(List<T> all, int requestedPage, int pageSize) {
            int pages = all.isEmpty() ? 0 : Math.max(1, (all.size() + pageSize - 1) / pageSize);
            int page = Math.max(1, requestedPage);
            if (pages == 0) {
                return new Page<>(List.of(), 1, 0, 0);
            }
            if (page > pages) {
                return new Page<>(List.of(), page, pages, all.size());
            }
            int start = (page - 1) * pageSize;
            int end = Math.min(all.size(), start + pageSize);
            return new Page<>(List.copyOf(all.subList(start, end)), page, pages, all.size());
        }
    }
}
