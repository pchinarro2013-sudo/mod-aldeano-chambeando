package com.aldeanos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

/**
 * Agacharse + clic derecho en un aldeano (mano vacia): cargarlo.
 * Agacharse + clic derecho en un bloque (mano vacia): soltar el de arriba.
 */
public class Aldeanos implements ModInitializer {
	private static final int MAXIMO = 5;
	private static final Map<UUID, List<Villager>> CARGADOS = new HashMap<>();

	@Override
	public void onInitialize() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND
					|| !(player instanceof ServerPlayer jugador)
					|| !(entity instanceof Villager aldeano)
					|| !jugador.isShiftKeyDown()) {
				return InteractionResult.PASS;
			}
			ItemStack mano = jugador.getItemInHand(hand);
			if (mano.isEmpty()) {
				Trabajos.parar(aldeano);
				cargar(jugador, aldeano);
				return InteractionResult.SUCCESS;
			}
			if (CARGADOS.values().stream().noneMatch(p -> p.contains(aldeano))
					&& Trabajos.asignar(aldeano, mano)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});

		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND
					|| !(player instanceof ServerPlayer jugador)
					|| !jugador.isShiftKeyDown()
					|| !jugador.getItemInHand(hand).isEmpty()) {
				return InteractionResult.PASS;
			}
			List<Villager> pila = CARGADOS.get(jugador.getUUID());
			if (pila == null || pila.isEmpty()) {
				return InteractionResult.PASS;
			}
			BlockPos destino = hit.getBlockPos().relative(hit.getDirection());
			Villager aldeano = pila.remove(pila.size() - 1);
			aldeano.teleportTo(destino.getX() + 0.5, destino.getY(), destino.getZ() + 0.5);
			liberar(aldeano);
			return InteractionResult.SUCCESS;
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer jugador : server.getPlayerList().getPlayers()) {
				seguir(jugador);
			}
			Trabajos.tick(server.getTickCount());
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> soltarTodos(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : new ArrayList<>(CARGADOS.keySet())) {
				soltarTodos(id);
			}
			Trabajos.pararTodos();
		});
	}

	private static void cargar(ServerPlayer jugador, Villager aldeano) {
		boolean yaCargado = CARGADOS.values().stream().anyMatch(p -> p.contains(aldeano));
		List<Villager> pila = CARGADOS.computeIfAbsent(jugador.getUUID(), id -> new ArrayList<>());
		if (yaCargado || pila.size() >= MAXIMO) {
			return;
		}
		aldeano.setNoAi(true);
		aldeano.setNoGravity(true);
		aldeano.setInvulnerable(true);
		pila.add(aldeano);
	}

	/** Mantiene la pila sobre la cabeza del jugador. */
	private static void seguir(ServerPlayer jugador) {
		List<Villager> pila = CARGADOS.get(jugador.getUUID());
		if (pila == null) {
			return;
		}
		pila.removeIf(Villager::isRemoved);
		if (!jugador.isAlive() || pila.stream().anyMatch(a -> a.level() != jugador.level())) {
			soltarTodos(jugador.getUUID());
			return;
		}
		double altura = jugador.getY() + 2.0;
		for (Villager aldeano : pila) {
			aldeano.teleportTo(jugador.getX(), altura, jugador.getZ());
			altura += 1.6;
		}
	}

	private static void liberar(Villager aldeano) {
		aldeano.setNoAi(false);
		aldeano.setNoGravity(false);
		aldeano.setInvulnerable(false);
	}

	private static void soltarTodos(UUID id) {
		List<Villager> pila = CARGADOS.remove(id);
		if (pila != null) {
			pila.forEach(Aldeanos::liberar);
		}
	}
}
