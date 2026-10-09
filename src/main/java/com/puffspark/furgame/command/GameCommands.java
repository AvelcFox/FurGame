package com.puffspark.furgame.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.puffspark.furgame.FurGameServer;
import com.puffspark.furgame.game.GameManager;
import com.puffspark.furgame.team.TeamData;
import com.puffspark.furgame.race.FurryRace;
import com.puffspark.furgame.race.RaceManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.block.BedBlock;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/**
 * Registers all /teamgame commands for match control, team management, and debug tools.
 */
public class GameCommands {

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerCommands(dispatcher, null);
        });
    }

    public static void register(GameManager gameManager) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerCommands(dispatcher, gameManager);
        });
    }

    private static GameManager getManager(GameManager explicit) {
        if (explicit != null) return explicit;
        FurGameServer server = FurGameServer.getInstance();
        return server != null ? server.getGameManager() : null;
    }

    public static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher, GameManager explicitManager) {
        dispatcher.register(literal("teamgame")
            // /teamgame start [force] (requires op level 2+)
            .then(literal("start")
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> {
                    GameManager gm = getManager(explicitManager);
                    if (gm == null) {
                        context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                        return 0;
                    }
                    boolean started = gm.startGame(false);
                    if (started) {
                        context.getSource().sendFeedback(() -> Text.literal("§aMatch successfully started!"), true);
                        return 1;
                    } else {
                        context.getSource().sendError(Text.literal("§cFailed to start match. Use §e/teamgame start force§c to start in debug mode."));
                        return 0;
                    }
                })
                .then(literal("force")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        if (gm == null) {
                            context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                            return 0;
                        }
                        boolean started = gm.startGame(true);
                        if (started) {
                            context.getSource().sendFeedback(() -> Text.literal("§aMatch force-started in DEBUG mode (validation bypassed)!"), true);
                            return 1;
                        } else {
                            context.getSource().sendError(Text.literal("§cFailed to force start match."));
                            return 0;
                        }
                    })
                )
            )
            // /teamgame skip (skip preparation to war, op level 2+)
            .then(literal("skip")
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> {
                    GameManager gm = getManager(explicitManager);
                    if (gm == null) {
                        context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                        return 0;
                    }
                    boolean skipped = gm.skipToWar();
                    if (skipped) {
                        context.getSource().sendFeedback(() -> Text.literal("§aSkipped preparation! WAR phase started."), true);
                        return 1;
                    } else {
                        context.getSource().sendError(Text.literal("§cCannot skip to WAR: game is not in PREPARATION phase."));
                        return 0;
                    }
                })
            )
            // /teamgame war (alias for skip to war)
            .then(literal("war")
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> {
                    GameManager gm = getManager(explicitManager);
                    if (gm == null) {
                        context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                        return 0;
                    }
                    boolean skipped = gm.skipToWar();
                    if (skipped) {
                        context.getSource().sendFeedback(() -> Text.literal("§aWAR phase started!"), true);
                        return 1;
                    } else {
                        context.getSource().sendError(Text.literal("§cCannot start WAR: game is not in PREPARATION phase."));
                        return 0;
                    }
                })
            )
            // /teamgame timer set <seconds> (op level 2+)
            .then(literal("timer")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("set")
                    .then(argument("seconds", IntegerArgumentType.integer(0))
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) {
                                context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                                return 0;
                            }
                            int seconds = IntegerArgumentType.getInteger(context, "seconds");
                            gm.setRemainingPrepTicks(seconds * 20L);
                            context.getSource().sendFeedback(() -> Text.literal("§aPreparation timer set to " + seconds + " seconds."), true);
                            return 1;
                        })
                    )
                )
            )
            // /teamgame tp lobby [player]
            .then(literal("tp")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("lobby")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cMust be run by a player or player must be specified."));
                            return 0;
                        }
                        gm.teleportToLobby(player.getUuid());
                        FurGameServer fg = FurGameServer.getInstance();
                        if (fg != null && fg.getLobbyGuiManager() != null) {
                            fg.getLobbyGuiManager().giveLobbyItems(player);
                        }
                        context.getSource().sendFeedback(() -> Text.literal("§aTeleported to Lobby."), false);
                        return 1;
                    })
                    .then(argument("target", EntityArgumentType.player())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "target");
                            gm.teleportToLobby(target.getUuid());
                            FurGameServer fg = FurGameServer.getInstance();
                            if (fg != null && fg.getLobbyGuiManager() != null) {
                                fg.getLobbyGuiManager().giveLobbyItems(target);
                            }
                            context.getSource().sendFeedback(() -> Text.literal("§aTeleported " + target.getName().getString() + " to Lobby."), true);
                            return 1;
                        })
                    )
                )
                // /teamgame tp game [player]
                .then(literal("game")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cMust be run by a player or player must be specified."));
                            return 0;
                        }
                        gm.teleportToGame(player.getUuid());
                        context.getSource().sendFeedback(() -> Text.literal("§aTeleported to Game World."), false);
                        return 1;
                    })
                    .then(argument("target", EntityArgumentType.player())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "target");
                            gm.teleportToGame(target.getUuid());
                            context.getSource().sendFeedback(() -> Text.literal("§aTeleported " + target.getName().getString() + " to Game World."), true);
                            return 1;
                        })
                    )
                )
                // /teamgame tp bed [targetOrTeam] [team]
                .then(literal("bed")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cMust be run by a player or target must be specified."));
                            return 0;
                        }
                        gm.teleportToBed(player.getUuid(), null);
                        context.getSource().sendFeedback(() -> Text.literal("§aTeleported to team bed."), false);
                        return 1;
                    })
                    .then(argument("targetOrTeam", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (int i = 1; i <= 8; i++) {
                                builder.suggest("team_" + i);
                            }
                            if (context.getSource().getServer() != null) {
                                for (String name : context.getSource().getServer().getPlayerNames()) {
                                    builder.suggest(name);
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            String arg = StringArgumentType.getString(context, "targetOrTeam");
                            ServerPlayerEntity executor = context.getSource().getPlayer();

                            if (arg.startsWith("team_") || (arg.length() == 1 && Character.isDigit(arg.charAt(0)))) {
                                String teamId = arg.startsWith("team_") ? arg : "team_" + arg;
                                if (executor == null) {
                                    context.getSource().sendError(Text.literal("§cSpecify target player: /teamgame tp bed <player> <team>"));
                                    return 0;
                                }
                                gm.teleportToBed(executor.getUuid(), teamId);
                                context.getSource().sendFeedback(() -> Text.literal("§aTeleported to " + teamId + " bed."), false);
                                return 1;
                            }

                            ServerPlayerEntity target = context.getSource().getServer().getPlayerManager().getPlayer(arg);
                            if (target != null) {
                                gm.teleportToBed(target.getUuid(), null);
                                context.getSource().sendFeedback(() -> Text.literal("§aTeleported " + target.getName().getString() + " to their bed."), true);
                                return 1;
                            } else {
                                context.getSource().sendError(Text.literal("§cUnknown player or team: " + arg));
                                return 0;
                            }
                        })
                        .then(argument("team", StringArgumentType.word())
                            .suggests((context, builder) -> {
                                for (int i = 1; i <= 8; i++) {
                                    builder.suggest("team_" + i);
                                }
                                return builder.buildFuture();
                            })
                            .executes(context -> {
                                GameManager gm = getManager(explicitManager);
                                if (gm == null) return 0;
                                String targetName = StringArgumentType.getString(context, "targetOrTeam");
                                String teamId = StringArgumentType.getString(context, "team");
                                if (!teamId.startsWith("team_")) {
                                    teamId = "team_" + teamId;
                                }
                                ServerPlayerEntity target = context.getSource().getServer().getPlayerManager().getPlayer(targetName);
                                if (target == null) {
                                    context.getSource().sendError(Text.literal("§cPlayer not found: " + targetName));
                                    return 0;
                                }
                                gm.teleportToBed(target.getUuid(), teamId);
                                String finalTeam = teamId;
                                context.getSource().sendFeedback(() -> Text.literal("§aTeleported " + target.getName().getString() + " to " + finalTeam + " bed."), true);
                                return 1;
                            })
                        )
                    )
                )
            )
            // /teamgame config autolobby [true|false]
            .then(literal("config")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("autolobby")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        if (gm == null) return 0;
                        boolean current = gm.isAutoTeleportToLobbyOnJoin();
                        context.getSource().sendFeedback(() -> Text.literal("§eAuto-teleport to Lobby on join is currently: " + (current ? "§aENABLED" : "§cDISABLED")), false);
                        return 1;
                    })
                    .then(argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            boolean val = BoolArgumentType.getBool(context, "enabled");
                            gm.setAutoTeleportToLobbyOnJoin(val);
                            context.getSource().sendFeedback(() -> Text.literal("§aAuto-teleport to Lobby on join set to: " + (val ? "§aENABLED" : "§cDISABLED")), true);
                            return 1;
                        })
                    )
                )
                .then(literal("keepinventory")
                    .executes(context -> {
                        FurGameServer s = FurGameServer.getInstance();
                        var mode = (s != null && s.getConfig() != null) ? s.getConfig().getInventoryKeepMode() : com.puffspark.furgame.config.FurGameConfig.InventoryKeepMode.KEEP_ALL;
                        context.getSource().sendFeedback(() -> Text.literal("§eРежим сохранения инвентаря: §a" + mode.name()), false);
                        return 1;
                    })
                    .then(argument("mode", StringArgumentType.word())
                        .suggests((c, b) -> {
                            for (com.puffspark.furgame.config.FurGameConfig.InventoryKeepMode m : com.puffspark.furgame.config.FurGameConfig.InventoryKeepMode.values()) b.suggest(m.name());
                            return b.buildFuture();
                        })
                        .executes(context -> {
                            String mStr = StringArgumentType.getString(context, "mode");
                            FurGameServer s = FurGameServer.getInstance();
                            if (s != null && s.getConfig() != null) {
                                try {
                                    com.puffspark.furgame.config.FurGameConfig.InventoryKeepMode mode = com.puffspark.furgame.config.FurGameConfig.InventoryKeepMode.valueOf(mStr.toUpperCase());
                                    s.getConfig().setInventoryKeepMode(mode);
                                    s.saveConfig();
                                    context.getSource().sendFeedback(() -> Text.literal("§aРежим сохранения инвентаря установлен на: §e" + mode.name()), true);
                                    return 1;
                                } catch (IllegalArgumentException e) {
                                    context.getSource().sendError(Text.literal("§cНедопустимый режим! Доступны: KEEP_ALL, BEDWARS, FULL_DROP"));
                                }
                            }
                            return 0;
                        })
                    )
                )
                .then(literal("races")
                    .executes(context -> {
                        FurGameServer s = FurGameServer.getInstance();
                        boolean enabled = (s != null && s.getConfig() != null) ? s.getConfig().isRacesEnabled() : true;
                        context.getSource().sendFeedback(() -> Text.literal("§eРежим Фурри Рас: " + (enabled ? "§aВКЛЮЧЕН" : "§cВЫКЛЮЧЕН")), false);
                        return 1;
                    })
                    .then(argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            boolean val = BoolArgumentType.getBool(context, "enabled");
                            FurGameServer s = FurGameServer.getInstance();
                            if (s != null && s.getConfig() != null) {
                                s.getConfig().setRacesEnabled(val);
                                s.saveConfig();
                                context.getSource().sendFeedback(() -> Text.literal("§aРежим Фурри Рас установлен на: " + (val ? "§aВКЛЮЧЕН" : "§cВЫКЛЮЧЕН")), true);
                                return 1;
                            }
                            return 0;
                        })
                    )
                )
                .then(literal("items")
                    .executes(context -> {
                        FurGameServer s = FurGameServer.getInstance();
                        boolean enabled = (s != null && s.getConfig() != null) ? s.getConfig().isTacticalItemsEnabled() : true;
                        context.getSource().sendFeedback(() -> Text.literal("§eТактические предметы: " + (enabled ? "§aВКЛЮЧЕНЫ" : "§cВЫКЛЮЧЕНЫ")), false);
                        return 1;
                    })
                    .then(argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            boolean val = BoolArgumentType.getBool(context, "enabled");
                            FurGameServer s = FurGameServer.getInstance();
                            if (s != null && s.getConfig() != null) {
                                s.getConfig().setTacticalItemsEnabled(val);
                                s.saveConfig();
                                context.getSource().sendFeedback(() -> Text.literal("§aТактические предметы установлены на: " + (val ? "§aВКЛЮЧЕНЫ" : "§cВЫКЛЮЧЕНЫ")), true);
                                return 1;
                            }
                            return 0;
                        })
                    )
                )
                .then(literal("autospawn")
                    .executes(context -> {
                        FurGameServer s = FurGameServer.getInstance();
                        boolean beds = (s != null && s.getConfig() != null) && s.getConfig().isAutoGenerateBeds();
                        boolean shops = (s != null && s.getConfig() != null) && s.getConfig().isAutoSpawnShopkeepers();
                        context.getSource().sendFeedback(() -> Text.literal(String.format("§eАвто-спавн: Кровати: %s§e, Торговцы: %s", (beds ? "§aДА" : "§cНЕТ"), (shops ? "§aДА" : "§cНЕТ"))), false);
                        return 1;
                    })
                    .then(argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            boolean val = BoolArgumentType.getBool(context, "enabled");
                            FurGameServer s = FurGameServer.getInstance();
                            if (s != null && s.getConfig() != null) {
                                s.getConfig().setAutoGenerateBeds(val);
                                s.getConfig().setAutoSpawnShopkeepers(val);
                                s.saveConfig();
                                context.getSource().sendFeedback(() -> Text.literal("§aАвтоматический спавн кроватей и торговцев установлен на: " + (val ? "§aВКЛЮЧЕН" : "§cВЫКЛЮЧЕН (ручная расстановка)")), true);
                                return 1;
                            }
                            return 0;
                        })
                    )
                )
                .then(literal("compass")
                    .executes(context -> {
                        FurGameServer s = FurGameServer.getInstance();
                        boolean enabled = (s != null && s.getConfig() != null) ? s.getConfig().isTopCompassEnabled() : true;
                        context.getSource().sendFeedback(() -> Text.literal("§eВерхний компас-лента на экране: " + (enabled ? "§aВКЛЮЧЕН" : "§cВЫКЛЮЧЕН")), false);
                        return 1;
                    })
                    .then(argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            boolean val = BoolArgumentType.getBool(context, "enabled");
                            FurGameServer s = FurGameServer.getInstance();
                            if (s != null && s.getConfig() != null) {
                                s.getConfig().setTopCompassEnabled(val);
                                s.saveConfig();
                                context.getSource().sendFeedback(() -> Text.literal("§aВерхний компас-лента на экране установлен на: " + (val ? "§aВКЛЮЧЕН" : "§cВЫКЛЮЧЕН")), true);
                                return 1;
                            }
                            return 0;
                        })
                    )
                )
            )
            // /teamgame lobby auto [true|false] and /teamgame lobby setspawn
            .then(literal("lobby")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("setspawn")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cMust be executed by a player."));
                            return 0;
                        }
                        String dimKey = player.getServerWorld().getRegistryKey().getValue().toString();
                        gm.setLobbySpawn(dimKey, player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
                        context.getSource().sendFeedback(() -> Text.literal(String.format("§aLobby spawn in [%s] updated to (%.1f, %.1f, %.1f) and saved to config!", dimKey, player.getX(), player.getY(), player.getZ())), true);
                        return 1;
                    })
                )
                .then(literal("auto")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        if (gm == null) return 0;
                        boolean current = gm.isAutoTeleportToLobbyOnJoin();
                        context.getSource().sendFeedback(() -> Text.literal("§eAuto-teleport to Lobby on join is currently: " + (current ? "§aENABLED" : "§cDISABLED")), false);
                        return 1;
                    })
                    .then(argument("enabled", BoolArgumentType.bool())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            boolean val = BoolArgumentType.getBool(context, "enabled");
                            gm.setAutoTeleportToLobbyOnJoin(val);
                            context.getSource().sendFeedback(() -> Text.literal("§aAuto-teleport to Lobby on join set to: " + (val ? "§aENABLED" : "§cDISABLED")), true);
                            return 1;
                        })
                    )
                )
            )
            // /teamgame beds spawn (requires op level 2+)
            .then(literal("beds")
                .requires(source -> source.hasPermissionLevel(2))
                .then(literal("spawn")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        if (gm == null) return 0;
                        String gameWorld = "minecraft:overworld";
                        gm.getBedManager().spawnAllBeds(gameWorld);
                        context.getSource().sendFeedback(() -> Text.literal("§aAll 8 team beds placed at team bases."), true);
                        return 1;
                    })
                )
            )
            // /teamgame setspawn <team_id> (requires op level 2+)
            .then(literal("setspawn")
                .requires(source -> source.hasPermissionLevel(2))
                .then(argument("team_id", StringArgumentType.word())
                    .suggests((c, b) -> {
                        for (int i = 1; i <= 8; i++) b.suggest("team_" + i);
                        return b.buildFuture();
                    })
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cКоманда должна выполняться игроком!"));
                            return 0;
                        }
                        String teamId = StringArgumentType.getString(context, "team_id");
                        if (!teamId.startsWith("team_")) teamId = "team_" + teamId;

                        TeamData team = gm.getTeamManager().getTeam(teamId);
                        if (team == null) {
                            context.getSource().sendError(Text.literal("§cНеизвестная команда: " + teamId));
                            return 0;
                        }

                        double x = player.getX();
                        double y = player.getY();
                        double z = player.getZ();
                        float yaw = player.getYaw();
                        float pitch = player.getPitch();

                        gm.getTeamManager().updateTeamSpawn(teamId, x, y, z, yaw, pitch);
                        FurGameServer s = FurGameServer.getInstance();
                        if (s != null) {
                            s.saveConfig();
                        }

                        String msg = String.format("§a✔ Точка спавна команды %s установлена: (%.1f, %.1f, %.1f) [yaw: %.1f, pitch: %.1f] и сохранена в конфигурацию!", team.getDisplayName(), x, y, z, yaw, pitch);
                        context.getSource().sendFeedback(() -> Text.literal(msg), true);
                        return 1;
                    })
                )
            )
            // /teamgame setbed <team_id> (requires op level 2+)
            .then(literal("setbed")
                .requires(source -> source.hasPermissionLevel(2))
                .then(argument("team_id", StringArgumentType.word())
                    .suggests((c, b) -> {
                        for (int i = 1; i <= 8; i++) b.suggest("team_" + i);
                        return b.buildFuture();
                    })
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cКоманда должна выполняться игроком!"));
                            return 0;
                        }
                        String teamId = StringArgumentType.getString(context, "team_id");
                        if (!teamId.startsWith("team_")) teamId = "team_" + teamId;

                        TeamData team = gm.getTeamManager().getTeam(teamId);
                        if (team == null) {
                            context.getSource().sendError(Text.literal("§cНеизвестная команда: " + teamId));
                            return 0;
                        }

                        HitResult hit = player.raycast(5.0, 0.0f, false);
                        int bedX = player.getBlockX();
                        int bedY = player.getBlockY();
                        int bedZ = player.getBlockZ();
                        if (hit instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
                            BlockPos pos = bhr.getBlockPos();
                            bedX = pos.getX();
                            bedY = pos.getY();
                            bedZ = pos.getZ();
                        }

                        gm.getTeamManager().updateTeamBed(teamId, bedX, bedY, bedZ);
                        FurGameServer s = FurGameServer.getInstance();
                        if (s != null) {
                            s.saveConfig();
                        }

                        String msg = String.format("§a✔ Кровать команды %s установлена на (%d, %d, %d) и сохранена в конфигурацию!", team.getDisplayName(), bedX, bedY, bedZ);
                        context.getSource().sendFeedback(() -> Text.literal(msg), true);
                        return 1;
                    })
                )
            )
            // /teamgame setshop <team_id> (requires op level 2+)
            .then(literal("setshop")
                .requires(source -> source.hasPermissionLevel(2))
                .then(argument("team_id", StringArgumentType.word())
                    .suggests((c, b) -> {
                        for (int i = 1; i <= 8; i++) b.suggest("team_" + i);
                        return b.buildFuture();
                    })
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cКоманда должна выполняться игроком!"));
                            return 0;
                        }
                        String teamId = StringArgumentType.getString(context, "team_id");
                        if (!teamId.startsWith("team_")) teamId = "team_" + teamId;

                        TeamData team = gm.getTeamManager().getTeam(teamId);
                        if (team == null) {
                            context.getSource().sendError(Text.literal("§cНеизвестная команда: " + teamId));
                            return 0;
                        }

                        double x = player.getX();
                        double y = player.getY();
                        double z = player.getZ();
                        float yaw = player.getYaw();

                        gm.getTeamManager().updateTeamShop(teamId, x, y, z, yaw);
                        FurGameServer s = FurGameServer.getInstance();
                        if (s != null) {
                            if (s.getShopManager() != null) {
                                s.getShopManager().spawnOrMoveShopkeeper(player.getServerWorld(), teamId, x, y, z, yaw);
                            }
                            s.saveConfig();
                        }

                        String msg = String.format("§a✔ Торговец команды %s перемещен на позицию (%.1f, %.1f, %.1f) и сохранен в конфигурацию!", team.getDisplayName(), x, y, z);
                        context.getSource().sendFeedback(() -> Text.literal(msg), true);
                        return 1;
                    })
                )
            )
            // /teamgame stop (requires op level 2+)
            .then(literal("stop")
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> {
                    GameManager gm = getManager(explicitManager);
                    if (gm == null) {
                        context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                        return 0;
                    }
                    gm.stopGame();
                    context.getSource().sendFeedback(() -> Text.literal("§eMatch stopped by administrator. Players returned to lobby."), true);
                    return 1;
                })
            )
            // /teamgame status (accessible to all)
            .then(literal("status")
                .executes(context -> {
                    GameManager gm = getManager(explicitManager);
                    if (gm == null) {
                        context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                        return 0;
                    }
                    String statusMsg = "§6[FurGame] Phase: §e" + gm.getPhase()
                            + "§6, Remaining Prep Ticks: §e" + gm.getRemainingPrepTicks()
                            + "§6, Active Teams: §e" + gm.getTeamManager().getActiveTeamsCount();
                    context.getSource().sendFeedback(() -> Text.literal(statusMsg), false);
                    return 1;
                })
            )
            // /teamgame teams (accessible to all)
            .then(literal("teams")
                .executes(context -> {
                    GameManager gm = getManager(explicitManager);
                    if (gm == null) {
                        context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                        return 0;
                    }
                    context.getSource().sendFeedback(() -> Text.literal("§6=== FurGame Teams ==="), false);
                    for (TeamData team : gm.getTeamManager().getAllTeams()) {
                        String line = "§b" + team.getId() + " §7(" + team.getMembers().size() + "/4) - "
                                + (team.isBedAlive() ? "§aBed Alive" : "§cBed Dead")
                                + (team.isEliminated() ? " §4[ELIMINATED]" : "");
                        context.getSource().sendFeedback(() -> Text.literal(line), false);
                    }
                    return 1;
                })
            )
            // /teamgame reload (requires op level 2+)
            .then(literal("reload")
                .requires(source -> source.hasPermissionLevel(2))
                .executes(context -> {
                    context.getSource().sendFeedback(() -> Text.literal("§aFurGame configuration reloaded."), true);
                    return 1;
                })
            )
            // /teamgame team ...
            .then(literal("team")
                // /teamgame team join <team>
                .then(literal("join")
                    .then(argument("teamId", StringArgumentType.word())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) {
                                context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                                return 0;
                            }
                            ServerPlayerEntity player = context.getSource().getPlayer();
                            if (player == null) {
                                context.getSource().sendError(Text.literal("Command can only be run by a player."));
                                return 0;
                            }
                            String teamId = StringArgumentType.getString(context, "teamId");
                            boolean success = gm.getTeamManager().assignPlayer(player.getUuid(), teamId);
                            if (success) {
                                context.getSource().sendFeedback(() -> Text.literal("§aYou joined team " + teamId), false);
                                return 1;
                            } else {
                                context.getSource().sendError(Text.literal("§cCould not join team " + teamId + " (team may be full or invalid)."));
                                return 0;
                            }
                        })
                    )
                )
                // /teamgame team leave
                .then(literal("leave")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        if (gm == null) {
                            context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                            return 0;
                        }
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null) {
                            context.getSource().sendError(Text.literal("Command can only be run by a player."));
                            return 0;
                        }
                        boolean removed = gm.getTeamManager().removePlayer(player.getUuid());
                        if (removed) {
                            context.getSource().sendFeedback(() -> Text.literal("§eYou left your team."), false);
                            return 1;
                        } else {
                            context.getSource().sendError(Text.literal("§cYou are not in any team."));
                            return 0;
                        }
                    })
                )
                // /teamgame team set <player> <team> (requires op level 2+)
                .then(literal("set")
                    .requires(source -> source.hasPermissionLevel(2))
                    .then(argument("player", EntityArgumentType.player())
                        .then(argument("teamId", StringArgumentType.word())
                            .executes(context -> {
                                GameManager gm = getManager(explicitManager);
                                if (gm == null) {
                                    context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                                    return 0;
                                }
                                ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "player");
                                String teamId = StringArgumentType.getString(context, "teamId");
                                boolean success = gm.getTeamManager().assignPlayer(target.getUuid(), teamId);
                                if (success) {
                                    context.getSource().sendFeedback(() -> Text.literal("§aAssigned " + target.getName().getString() + " to " + teamId), true);
                                    return 1;
                                } else {
                                    context.getSource().sendError(Text.literal("§cCould not assign player to team " + teamId));
                                    return 0;
                                }
                            })
                        )
                    )
                )
                // /teamgame team info <team>
                .then(literal("info")
                    .then(argument("teamId", StringArgumentType.word())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) {
                                context.getSource().sendError(Text.literal("§cGameManager is not initialized yet."));
                                return 0;
                            }
                            String teamId = StringArgumentType.getString(context, "teamId");
                            TeamData team = gm.getTeamManager().getTeam(teamId);
                            if (team == null) {
                                context.getSource().sendError(Text.literal("§cTeam not found: " + teamId));
                                return 0;
                            }
                            context.getSource().sendFeedback(() -> Text.literal("§6Team " + team.getId() + ": " + team.getMembers().size() + "/4 players, Bed: " + (team.isBedAlive() ? "Alive" : "Dead") + ", Eliminated: " + team.isEliminated()), false);
                            return 1;
                        })
                    )
                )
                // /teamgame team setspawn <teamId> (requires op level 2+)
                .then(literal("setspawn")
                    .requires(source -> source.hasPermissionLevel(2))
                    .then(argument("teamId", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (int i = 1; i <= 8; i++) builder.suggest("team_" + i);
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            ServerPlayerEntity player = context.getSource().getPlayer();
                            if (player == null || gm == null) {
                                context.getSource().sendError(Text.literal("Command can only be run by a player."));
                                return 0;
                            }
                            String teamId = StringArgumentType.getString(context, "teamId");
                            if (!teamId.startsWith("team_")) teamId = "team_" + teamId;
                            gm.setTeamSpawn(teamId, player.getX(), player.getY(), player.getZ(), player.getYaw());
                            String finalTeam = teamId;
                            context.getSource().sendFeedback(() -> Text.literal(String.format("§aSpawn for %s set to (%.1f, %.1f, %.1f) and saved to config!", finalTeam, player.getX(), player.getY(), player.getZ())), true);
                            return 1;
                        })
                    )
                )
                // /teamgame team setbed <teamId> [x y z] (requires op level 2+)
                .then(literal("setbed")
                    .requires(source -> source.hasPermissionLevel(2))
                    .then(argument("teamId", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (int i = 1; i <= 8; i++) builder.suggest("team_" + i);
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            ServerPlayerEntity player = context.getSource().getPlayer();
                            if (player == null || gm == null) {
                                context.getSource().sendError(Text.literal("Command can only be run by a player."));
                                return 0;
                            }
                            String teamId = StringArgumentType.getString(context, "teamId");
                            if (!teamId.startsWith("team_")) teamId = "team_" + teamId;

                            // Raycast up to 6 blocks to see if player is looking directly at a bed
                            HitResult hit = player.raycast(6.0, 0.0f, false);
                            BlockPos bedPos = null;
                            boolean detectedBedBlock = false;
                            if (hit.getType() == HitResult.Type.BLOCK) {
                                BlockPos hitPos = ((BlockHitResult) hit).getBlockPos();
                                if (player.getServerWorld().getBlockState(hitPos).getBlock() instanceof BedBlock) {
                                    bedPos = hitPos;
                                    detectedBedBlock = true;
                                }
                            }
                            // If not looking at a bed, check feet and down
                            if (bedPos == null) {
                                BlockPos feet = player.getBlockPos();
                                if (player.getServerWorld().getBlockState(feet).getBlock() instanceof BedBlock) {
                                    bedPos = feet;
                                    detectedBedBlock = true;
                                } else if (player.getServerWorld().getBlockState(feet.down()).getBlock() instanceof BedBlock) {
                                    bedPos = feet.down();
                                    detectedBedBlock = true;
                                } else {
                                    bedPos = feet;
                                }
                            }

                            int bx = bedPos.getX();
                            int by = bedPos.getY();
                            int bz = bedPos.getZ();
                            gm.setTeamBed(teamId, bx, by, bz);
                            String finalTeam = teamId;
                            boolean wasDetected = detectedBedBlock;
                            context.getSource().sendFeedback(() -> Text.literal(String.format("§a[Bed] Кровать для %s успешно привязана к %s [%d, %d, %d] и сохранена в конфиг!", finalTeam, wasDetected ? "блоку кровати" : "координатам", bx, by, bz)), true);
                            return 1;
                        })
                        .then(argument("x", IntegerArgumentType.integer())
                            .then(argument("y", IntegerArgumentType.integer())
                                .then(argument("z", IntegerArgumentType.integer())
                                    .executes(context -> {
                                        GameManager gm = getManager(explicitManager);
                                        if (gm == null) return 0;
                                        String teamId = StringArgumentType.getString(context, "teamId");
                                        if (!teamId.startsWith("team_")) teamId = "team_" + teamId;
                                        int bx = IntegerArgumentType.getInteger(context, "x");
                                        int by = IntegerArgumentType.getInteger(context, "y");
                                        int bz = IntegerArgumentType.getInteger(context, "z");
                                        gm.setTeamBed(teamId, bx, by, bz);
                                        String finalTeam = teamId;
                                        context.getSource().sendFeedback(() -> Text.literal(String.format("§a[Bed] Кровать для %s установлена на координаты [%d, %d, %d] и сохранена!", finalTeam, bx, by, bz)), true);
                                        return 1;
                                    })
                                )
                            )
                        )
                    )
                )
            )
            // /teamgame race ...
            .then(literal("race")
                // /teamgame race list
                .then(literal("list")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        RaceManager rm = (gm != null) ? gm.getRaceManager() : null;
                        if (rm == null) {
                            context.getSource().sendError(Text.literal("§cRaceManager is not initialized."));
                            return 0;
                        }
                        context.getSource().sendFeedback(() -> Text.literal("§6§l=== ДОСТУПНЫЕ ФУРРИ РАСЫ ==="), false);
                        for (FurryRace race : rm.getAllRaces()) {
                            MutableText line = Text.literal(" " + race.getFormattedName() + " §7— " + race.getDescription() + " ");
                            String hoverText = "§e" + race.getFormattedName() + "\n"
                                    + "§6Активная способность: §f" + race.getAbilityName() + " §7(" + race.getAbilityCooldownSeconds() + "с КД)\n"
                                    + "§7" + race.getAbilityDescription() + "\n"
                                    + "§cБалансировочный дебафф: §f" + race.getDebuffName() + "\n"
                                    + "§7" + race.getDebuffDescription() + "\n"
                                    + "§bЗдоровье: §f" + ((int) race.getMaxHealth()) + " HP (" + ((int) race.getMaxHealth() / 2) + " сердец)\n"
                                    + "§bРост/Размер: §f" + String.format("%.2f", race.getScale()) + "x\n"
                                    + "§aКликните, чтобы выбрать!";
                            MutableText btn = Text.literal("§a§l[ВЫБРАТЬ]")
                                .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/teamgame race choose " + race.getId()))
                                              .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hoverText))));
                            context.getSource().sendFeedback(() -> line.append(btn), false);
                        }
                        context.getSource().sendFeedback(() -> Text.literal("§7Выберите расу кликом по кнопке или командой: §e/teamgame race choose <раса>"), false);
                        context.getSource().sendFeedback(() -> Text.literal("§7Активация способности в игре: §eShift + ПКМ §7или §e/teamgame race cast"), false);
                        return 1;
                    })
                )
                // /teamgame race cast
                .then(literal("cast")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cТолько игроки могут использовать способности."));
                            return 0;
                        }
                        if (gm.getPhase() != com.puffspark.furgame.game.GamePhase.PREPARATION && gm.getPhase() != com.puffspark.furgame.game.GamePhase.WAR) {
                            context.getSource().sendError(Text.literal("§cСпособности можно использовать только во время игры (Подготовка/Война)!"));
                            return 0;
                        }
                        if (gm.getRaceManager().tryActivateAbility(player)) {
                            return 1;
                        }
                        return 0;
                    })
                )
                // /teamgame race ability (alias for cast)
                .then(literal("ability")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) {
                            context.getSource().sendError(Text.literal("§cТолько игроки могут использовать способности."));
                            return 0;
                        }
                        if (gm.getPhase() != com.puffspark.furgame.game.GamePhase.PREPARATION && gm.getPhase() != com.puffspark.furgame.game.GamePhase.WAR) {
                            context.getSource().sendError(Text.literal("§cСпособности можно использовать только во время игры (Подготовка/Война)!"));
                            return 0;
                        }
                        if (gm.getRaceManager().tryActivateAbility(player)) {
                            return 1;
                        }
                        return 0;
                    })
                )
                // /teamgame race choose <raceId>
                .then(literal("choose")
                    .then(argument("raceId", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            for (FurryRace r : FurryRace.values()) builder.suggest(r.getId());
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            ServerPlayerEntity player = context.getSource().getPlayer();
                            if (player == null || gm == null) {
                                context.getSource().sendError(Text.literal("§cТолько игроки могут выбирать расу."));
                                return 0;
                            }
                            if (gm.getPhase() == com.puffspark.furgame.game.GamePhase.WAR && !context.getSource().hasPermissionLevel(2)) {
                                context.getSource().sendError(Text.literal("§cНельзя менять расу во время активной фазы ВОЙНЫ!"));
                                return 0;
                            }
                            String raceId = StringArgumentType.getString(context, "raceId");
                            FurryRace race = FurryRace.fromId(raceId);
                            if (race == null) {
                                context.getSource().sendError(Text.literal("§cНеизвестная раса: " + raceId + ". Введите /teamgame race list для списка."));
                                return 0;
                            }
                            gm.getRaceManager().setPlayerRace(player.getUuid(), race);
                            return 1;
                        })
                    )
                )
                // /teamgame race set <player> <raceId> (requires op level 2+)
                .then(literal("set")
                    .requires(source -> source.hasPermissionLevel(2))
                    .then(argument("player", EntityArgumentType.player())
                        .then(argument("raceId", StringArgumentType.word())
                            .suggests((context, builder) -> {
                                for (FurryRace r : FurryRace.values()) builder.suggest(r.getId());
                                return builder.buildFuture();
                            })
                            .executes(context -> {
                                GameManager gm = getManager(explicitManager);
                                if (gm == null) return 0;
                                ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "player");
                                String raceId = StringArgumentType.getString(context, "raceId");
                                FurryRace race = FurryRace.fromId(raceId);
                                if (race == null) {
                                    context.getSource().sendError(Text.literal("§cНеизвестная раса: " + raceId));
                                    return 0;
                                }
                                gm.getRaceManager().setPlayerRace(target.getUuid(), race);
                                context.getSource().sendFeedback(() -> Text.literal("§aИгроку " + target.getName().getString() + " установлена раса: " + race.getFormattedName()), true);
                                return 1;
                            })
                        )
                    )
                )
                // /teamgame race info [player]
                .then(literal("info")
                    .executes(context -> {
                        GameManager gm = getManager(explicitManager);
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null || gm == null) return 0;
                        FurryRace race = gm.getRaceManager().getPlayerRace(player.getUuid());
                        if (race == null) {
                            context.getSource().sendFeedback(() -> Text.literal("§eУ вас пока не выбрана раса. Используйте: §a/teamgame race list"), false);
                        } else {
                            context.getSource().sendFeedback(() -> Text.literal("§6§l=== ВАША РАСА: " + race.getFormattedName() + " §6§l==="), false);
                            context.getSource().sendFeedback(() -> Text.literal("§7" + race.getDescription()), false);
                            context.getSource().sendFeedback(() -> Text.literal("§6⚡ Активная способность: §f" + race.getAbilityName() + " §7(КД: " + race.getAbilityCooldownSeconds() + "с)"), false);
                            context.getSource().sendFeedback(() -> Text.literal("   §7" + race.getAbilityDescription()), false);
                            int cdRem = gm.getRaceManager().getRemainingCooldownSeconds(player.getUuid());
                            if (cdRem > 0) {
                                context.getSource().sendFeedback(() -> Text.literal("   §c⏳ Перезарядка: " + cdRem + "с"), false);
                            } else {
                                context.getSource().sendFeedback(() -> Text.literal("   §a✔ Готова к использованию! §7(Shift + ПКМ)"), false);
                            }
                            context.getSource().sendFeedback(() -> Text.literal("§c⚠ Балансировочный дебафф: §f" + race.getDebuffName()), false);
                            context.getSource().sendFeedback(() -> Text.literal("   §7" + race.getDebuffDescription()), false);
                            context.getSource().sendFeedback(() -> Text.literal("§b❤ Здоровье: §f" + ((int) race.getMaxHealth()) + " HP (" + ((int) race.getMaxHealth() / 2) + " сердец) | §bРазмер: §f" + String.format("%.2f", race.getScale()) + "x"), false);
                            for (var effect : race.getPassiveEffects()) {
                                context.getSource().sendFeedback(() -> Text.literal("§a✔ Пассивный эффект: §e" + effect.displayDescription()), false);
                            }
                            if (race.isFallDamageImmune()) {
                                context.getSource().sendFeedback(() -> Text.literal("§a✔ Особенность: §bПолный иммунитет к урону от падений!"), false);
                            }
                            if (race.isFireImmune()) {
                                context.getSource().sendFeedback(() -> Text.literal("§a✔ Особенность: §cПолный иммунитет к огню и лаве!"), false);
                            }
                        }
                        return 1;
                    })
                    .then(argument("player", EntityArgumentType.player())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "player");
                            FurryRace race = gm.getRaceManager().getPlayerRace(target.getUuid());
                            if (race == null) {
                                context.getSource().sendFeedback(() -> Text.literal("§7У " + target.getName().getString() + " не выбрана раса."), false);
                            } else {
                                context.getSource().sendFeedback(() -> Text.literal("§6Раса " + target.getName().getString() + ": " + race.getFormattedName() + " §7(" + race.getDescription() + ")"), false);
                                context.getSource().sendFeedback(() -> Text.literal("§6Способность: §f" + race.getAbilityName() + " §7| §cДебафф: §f" + race.getDebuffName()), false);
                            }
                            return 1;
                        })
                    )
                )
                // /teamgame race reset <player> (requires op level 2+)
                .then(literal("reset")
                    .requires(source -> source.hasPermissionLevel(2))
                    .then(argument("player", EntityArgumentType.player())
                        .executes(context -> {
                            GameManager gm = getManager(explicitManager);
                            if (gm == null) return 0;
                            ServerPlayerEntity target = EntityArgumentType.getPlayer(context, "player");
                            gm.getRaceManager().removePlayerRace(target.getUuid());
                            context.getSource().sendFeedback(() -> Text.literal("§eРаса игрока " + target.getName().getString() + " сброшена."), true);
                            return 1;
                        })
                    )
                )
            )
            // /teamgame recall
            .then(literal("recall")
                .executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    if (player == null) return 0;
                    FurGameServer server = FurGameServer.getInstance();
                    if (server != null && server.getRecallManager() != null) {
                        return server.getRecallManager().startRecall(player) ? 1 : 0;
                    }
                    return 0;
                })
            )
            // /teamgame glyph
            .then(literal("glyph")
                .executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    if (player == null) return 0;
                    FurGameServer server = FurGameServer.getInstance();
                    if (server != null && server.getGlyphManager() != null && server.getTeamManager() != null) {
                        var team = server.getTeamManager().getPlayerTeam(player.getUuid());
                        if (team == null) {
                            context.getSource().sendError(Text.literal("§cУ вас нет команды!"));
                            return 0;
                        }
                        return server.getGlyphManager().activateGlyph(team.getId(), player.getUuid()) ? 1 : 0;
                    }
                    return 0;
                })
            )
            // /teamgame shop
            .then(literal("shop")
                .executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    if (player == null) return 0;
                    FurGameServer server = FurGameServer.getInstance();
                    if (server != null && server.getTeamManager() != null) {
                        var team = server.getTeamManager().getPlayerTeam(player.getUuid());
                        if (team == null) {
                            context.getSource().sendError(Text.literal("§cВы не состоите в команде!"));
                            return 0;
                        }
                        double dist = Math.hypot(player.getX() - team.getBasePosition().x(), player.getZ() - team.getBasePosition().z());
                        if (dist > 30.0) {
                            context.getSource().sendError(Text.literal("§cМагазин доступен только на территории вашей базы (в радиусе 30м)!"));
                            return 0;
                        }
                        if (server.getShopManager() != null) {
                            server.getShopManager().openShop(player);
                            return 1;
                        }
                    }
                    return 0;
                })
            )
        );

        // Top-level aliases: /recall, /glyph, /shop, /race, /team
        dispatcher.register(literal("recall")
            .executes(context -> {
                ServerPlayerEntity player = context.getSource().getPlayer();
                if (player == null) return 0;
                FurGameServer server = FurGameServer.getInstance();
                if (server != null && server.getRecallManager() != null) {
                    return server.getRecallManager().startRecall(player) ? 1 : 0;
                }
                return 0;
            })
        );

        dispatcher.register(literal("glyph")
            .executes(context -> {
                ServerPlayerEntity player = context.getSource().getPlayer();
                if (player == null) return 0;
                FurGameServer server = FurGameServer.getInstance();
                if (server != null && server.getGlyphManager() != null && server.getTeamManager() != null) {
                    var team = server.getTeamManager().getPlayerTeam(player.getUuid());
                    if (team == null) {
                        context.getSource().sendError(Text.literal("§cУ вас нет команды!"));
                        return 0;
                    }
                    return server.getGlyphManager().activateGlyph(team.getId(), player.getUuid()) ? 1 : 0;
                }
                return 0;
            })
        );

        dispatcher.register(literal("shop")
            .executes(context -> {
                ServerPlayerEntity player = context.getSource().getPlayer();
                if (player == null) return 0;
                FurGameServer server = FurGameServer.getInstance();
                if (server != null && server.getTeamManager() != null) {
                    var team = server.getTeamManager().getPlayerTeam(player.getUuid());
                    if (team == null) {
                        context.getSource().sendError(Text.literal("§cВы не состоите в команде!"));
                        return 0;
                    }
                    double dist = Math.hypot(player.getX() - team.getBasePosition().x(), player.getZ() - team.getBasePosition().z());
                    if (dist > 30.0) {
                        context.getSource().sendError(Text.literal("§cМагазин доступен только на территории вашей базы (в радиусе 30м)!"));
                        return 0;
                    }
                    if (server.getShopManager() != null) {
                        server.getShopManager().openShop(player);
                        return 1;
                    }
                }
                return 0;
            })
        );

        dispatcher.register(literal("race")
            .executes(context -> {
                ServerPlayerEntity player = context.getSource().getPlayer();
                if (player == null) return 0;
                FurGameServer server = FurGameServer.getInstance();
                if (server != null && server.getConfig() != null && !server.getConfig().isRacesEnabled()) {
                    context.getSource().sendError(Text.literal("§cФурри расы отключены администратором на этом матче!"));
                    return 0;
                }
                if (server != null && server.getLobbyGuiManager() != null) {
                    server.getLobbyGuiManager().openRaceSelector(player);
                    return 1;
                }
                return 0;
            })
            .then(literal("list")
                .executes(context -> {
                    ServerCommandSource source = context.getSource();
                    FurGameServer server = FurGameServer.getInstance();
                    if (server != null && server.getConfig() != null && !server.getConfig().isRacesEnabled()) {
                        source.sendError(Text.literal("§cФурри расы отключены администратором на этом матче!"));
                        return 0;
                    }
                    RaceManager rm = (server != null) ? server.getRaceManager() : null;
                    if (rm == null) {
                        source.sendError(Text.literal("§cRaceManager не инициализирован."));
                        return 0;
                    }
                    source.sendFeedback(() -> Text.literal("§6§l=== ДОСТУПНЫЕ ФУРРИ РАСЫ ==="), false);
                    for (FurryRace race : rm.getAllRaces()) {
                        MutableText line = Text.literal(" " + race.getFormattedName() + " §7— " + race.getDescription() + " ");
                        String hoverText = "§e" + race.getFormattedName() + "\n"
                                + "§6Активная способность: §f" + race.getAbilityName() + " §7(" + race.getAbilityCooldownSeconds() + "с КД)\n"
                                + "§7" + race.getAbilityDescription() + "\n"
                                + "§cБалансировочный дебафф: §f" + race.getDebuffName() + "\n"
                                + "§7" + race.getDebuffDescription() + "\n"
                                + "§bЗдоровье: §f" + ((int) race.getMaxHealth()) + " HP (" + ((int) race.getMaxHealth() / 2) + " сердец)\n"
                                + "§aКликните, чтобы выбрать!";
                        MutableText btn = Text.literal("§a§l[ВЫБРАТЬ]")
                            .styled(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/race choose " + race.getId()))
                                          .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hoverText))));
                        source.sendFeedback(() -> line.append(btn), false);
                    }
                    return 1;
                })
            )
            .then(literal("choose")
                .then(argument("race_id", StringArgumentType.word())
                    .suggests((c, b) -> {
                        for (FurryRace r : FurryRace.values()) b.suggest(r.getId());
                        return b.buildFuture();
                    })
                    .executes(context -> {
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null) return 0;
                        FurGameServer server = FurGameServer.getInstance();
                        if (server != null && server.getConfig() != null && !server.getConfig().isRacesEnabled()) {
                            context.getSource().sendError(Text.literal("§cФурри расы отключены администратором на этом матче!"));
                            return 0;
                        }
                        String raceId = StringArgumentType.getString(context, "race_id");
                        FurryRace race = FurryRace.fromId(raceId);
                        if (race == null) {
                            context.getSource().sendError(Text.literal("§cНеизвестная раса: " + raceId));
                            return 0;
                        }
                        if (server != null && server.getRaceManager() != null) {
                            server.getRaceManager().setPlayerRace(player.getUuid(), race);
                            context.getSource().sendFeedback(() -> Text.literal("§a✔ Вы успешно выбрали расу: " + race.getFormattedName()), false);
                            return 1;
                        }
                        return 0;
                    })
                )
            )
        );

        dispatcher.register(literal("team")
            .executes(context -> {
                ServerPlayerEntity player = context.getSource().getPlayer();
                if (player == null) return 0;
                FurGameServer server = FurGameServer.getInstance();
                if (server != null && server.getLobbyGuiManager() != null) {
                    server.getLobbyGuiManager().openTeamSelector(player);
                    return 1;
                }
                return 0;
            })
            .then(literal("join")
                .then(argument("team_id", StringArgumentType.word())
                    .suggests((c, b) -> {
                        for (int i = 1; i <= 8; i++) b.suggest("team_" + i);
                        return b.buildFuture();
                    })
                    .executes(context -> {
                        ServerPlayerEntity player = context.getSource().getPlayer();
                        if (player == null) return 0;
                        String teamId = StringArgumentType.getString(context, "team_id");
                        FurGameServer server = FurGameServer.getInstance();
                        if (server != null && server.getTeamManager() != null) {
                            TeamData targetTeam = server.getTeamManager().getTeam(teamId);
                            if (targetTeam == null) {
                                context.getSource().sendError(Text.literal("§cКоманда не найдена: " + teamId));
                                return 0;
                            }
                            if (targetTeam.getMembers().size() >= 4) {
                                context.getSource().sendError(Text.literal("§cКоманда " + targetTeam.getDisplayName() + " заполнена (4/4)!"));
                                return 0;
                            }
                            server.getTeamManager().joinTeam(teamId, player.getUuid());
                            context.getSource().sendFeedback(() -> Text.literal("§a✔ Вы вступили в команду: §l" + targetTeam.getDisplayName()), false);
                            return 1;
                        }
                        return 0;
                    })
                )
            )
            .then(literal("leave")
                .executes(context -> {
                    ServerPlayerEntity player = context.getSource().getPlayer();
                    if (player == null) return 0;
                    FurGameServer server = FurGameServer.getInstance();
                    if (server != null && server.getTeamManager() != null) {
                        TeamData currentTeam = server.getTeamManager().getPlayerTeam(player.getUuid());
                        if (currentTeam == null) {
                            context.getSource().sendError(Text.literal("§cВы не состоите ни в одной команде."));
                            return 0;
                        }
                        server.getTeamManager().leaveTeam(player.getUuid());
                        context.getSource().sendFeedback(() -> Text.literal("§eВы покинули команду " + currentTeam.getDisplayName() + "."), false);
                        return 1;
                    }
                    return 0;
                })
            )
        );
    }
}
