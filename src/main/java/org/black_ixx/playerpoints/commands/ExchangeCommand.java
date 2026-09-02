package org.black_ixx.playerpoints.commands;

import dev.rosewood.rosegarden.command.argument.ArgumentHandlers;
import dev.rosewood.rosegarden.command.framework.ArgumentsDefinition;
import dev.rosewood.rosegarden.command.framework.CommandContext;
import dev.rosewood.rosegarden.command.framework.CommandInfo;
import dev.rosewood.rosegarden.command.framework.annotation.RoseExecutable;
import dev.rosewood.rosegarden.utils.StringPlaceholders;
import java.util.UUID;
import java.util.function.Consumer;
import org.black_ixx.playerpoints.PlayerPoints;
import org.black_ixx.playerpoints.commands.arguments.StringSuggestingArgumentHandler;
import org.black_ixx.playerpoints.models.Tuple;
import org.black_ixx.playerpoints.util.PointsUtils;
import org.black_ixx.playerpoints.util.TimeUtils;
import org.bukkit.command.CommandSender;

public class ExchangeCommand extends BasePointsCommand {

    public ExchangeCommand(PlayerPoints playerPoints) {
        super(playerPoints);
    }

    private abstract static class ExchangeOperation extends BasePointsCommand {

        protected ExchangeOperation(PlayerPoints playerPoints) {
            super(playerPoints);
        }

        protected void resolve(CommandSender sender, String target, Consumer<Tuple<java.util.UUID, String>> callback) {
            PointsUtils.getPlayerByName(target, player -> {
                if (player == null) {
                    this.localeManager.sendCommandMessage(sender, target.startsWith("*") ? "unknown-account" : "unknown-player",
                            StringPlaceholders.of(target.startsWith("*") ? "account" : "player", target));
                    return;
                }
                callback.accept(player);
            });
        }

        protected StringSuggestingArgumentHandler targets() {
            return new StringSuggestingArgumentHandler(PointsUtils::getPlayerTabComplete);
        }

        protected void sendResult(CommandSender sender, Tuple<java.util.UUID, String> player, boolean success, String successKey, String failureKey) {
            StringPlaceholders placeholders = TemporaryCommand.placeholders(this.playerPoints, player, -1);
            this.playerPoints.getScheduler().runTask(() -> this.localeManager.sendCommandMessage(sender,
                    success ? successKey : failureKey, placeholders));
        }

    }

    public static class ToTemporary extends ExchangeOperation {

        public ToTemporary(PlayerPoints playerPoints) {
            super(playerPoints);
        }

        @RoseExecutable
        public void execute(CommandContext context, String target, Integer amount, String duration) {
            CommandSender sender = context.getSender();
            if (amount <= 0) {
                this.localeManager.sendCommandMessage(sender, "invalid-amount");
                return;
            }

            long durationMillis = TimeUtils.parseDurationMillis(duration);
            if (durationMillis < 0 || Long.MAX_VALUE - System.currentTimeMillis() < durationMillis) {
                this.localeManager.sendCommandMessage(sender, "command-temporary-invalid-duration");
                return;
            }
            long expiresAt = System.currentTimeMillis() + durationMillis;
            UUID source = PointsUtils.getSenderUUID(sender);

            this.resolve(sender, target, player -> this.playerPoints.getScheduler().runTaskAsync(() -> {
                boolean success = this.api.exchangePermanentToTemporary(player.getFirst(), source, amount, expiresAt);
                this.sendResult(sender, player, success, "command-exchange-to-temporary-success", "command-exchange-not-enough-permanent");
            }));
        }

        @Override
        protected CommandInfo createCommandInfo() {
            return CommandInfo.builder("temporary").aliases("temp")
                    .arguments(ArgumentsDefinition.builder()
                            .required("target", this.targets())
                            .required("amount", ArgumentHandlers.INTEGER)
                            .required("duration", ArgumentHandlers.STRING)
                            .build())
                    .build();
        }

    }

    public static class ToPermanent extends ExchangeOperation {

        public ToPermanent(PlayerPoints playerPoints) {
            super(playerPoints);
        }

        @RoseExecutable
        public void execute(CommandContext context, String target, Integer amount) {
            CommandSender sender = context.getSender();
            if (amount <= 0) {
                this.localeManager.sendCommandMessage(sender, "invalid-amount");
                return;
            }
            UUID source = PointsUtils.getSenderUUID(sender);

            this.resolve(sender, target, player -> this.playerPoints.getScheduler().runTaskAsync(() -> {
                boolean success = this.api.exchangeTemporaryToPermanent(player.getFirst(), source, amount);
                this.sendResult(sender, player, success, "command-exchange-to-permanent-success", "command-exchange-not-enough-temporary");
            }));
        }

        @Override
        protected CommandInfo createCommandInfo() {
            return CommandInfo.builder("permanent").aliases("perm")
                    .arguments(ArgumentsDefinition.builder()
                            .required("target", this.targets())
                            .required("amount", ArgumentHandlers.INTEGER)
                            .build())
                    .build();
        }

    }

    @Override
    protected CommandInfo createCommandInfo() {
        return CommandInfo.builder("exchange").aliases("swap")
                .descriptionKey("command-exchange-description")
                .permission("playerpoints.exchange")
                .arguments(ArgumentsDefinition.builder().requiredSub("destination",
                        new ToTemporary(this.playerPoints), new ToPermanent(this.playerPoints)))
                .build();
    }

}
