package com.aldeanos;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Los aldeanos trabajan quietos, en un radio de 8 bloques, y guardan en el cofre mas cercano. */
final class Trabajos {
	private enum Oficio { MINERO, LENADOR, GRANJERO, FUNDIDOR, ARTESANO, CONSTRUCTOR }

	private static final int RADIO = 8;
	private static final int FONDO = 3;
	/** La estatua vista de frente: O oro, D diamante, E esmeralda, R redstone, C carbon. */
	private static final String[] PLANO = {
		" O O O O ",
		" OOOOOOO ",
		" CCCCCCC ",
		" CCCCCCC ",
		" CDECEDC ",
		" CCCCCCC ",
		" CCOOOCC ",
		"RRRDDDRRR",
		"RRRRORRRR",
		"RRRRORRRR",
		"OORRRRROO",
		"  CCCCC  ",
		"  CC CC  ",
		"  CC CC  ",
	};
	private static BlockPos obra;
	private static Level mundoObra;
	private static final Map<Villager, Oficio> ACTIVOS = new HashMap<>();

	static boolean asignar(Villager aldeano, ItemStack mano) {
		String nombre = mano.getItem().getDescriptionId();
		Oficio oficio;
		if (mano.getItem() == Items.STICK) {
			parar(aldeano);
			return true;
		} else if (nombre.endsWith("_pickaxe")) {
			oficio = Oficio.MINERO;
		} else if (nombre.endsWith("_axe")) {
			oficio = Oficio.LENADOR;
		} else if (nombre.endsWith("_hoe")) {
			oficio = Oficio.GRANJERO;
		} else if (mano.getItem() == Items.FURNACE) {
			oficio = Oficio.FUNDIDOR;
		} else if (mano.getItem() == Items.CRAFTING_TABLE) {
			oficio = Oficio.ARTESANO;
		} else if (mano.getItem() == Items.PAPER) {
			oficio = Oficio.CONSTRUCTOR;
			if (!ACTIVOS.containsValue(Oficio.CONSTRUCTOR)) {
				obra = aldeano.blockPosition().offset(3, 0, 0);
				mundoObra = aldeano.level();
			}
		} else {
			return false;
		}
		ACTIVOS.put(aldeano, oficio);
		aldeano.setNoAi(true);
		return true;
	}

	static void parar(Villager aldeano) {
		if (ACTIVOS.remove(aldeano) != null) {
			aldeano.setNoAi(false);
		}
	}

	static void pararTodos() {
		ACTIVOS.keySet().forEach(a -> a.setNoAi(false));
		ACTIVOS.clear();
	}

	/** Una accion cada 2 segundos por aldeano. */
	static void tick(int ticks) {
		if (ticks % 40 != 0) {
			return;
		}
		ACTIVOS.keySet().removeIf(Villager::isRemoved);
		for (Map.Entry<Villager, Oficio> entrada : ACTIVOS.entrySet()) {
			Villager aldeano = entrada.getKey();
			if (!(aldeano.level() instanceof ServerLevel mundo)) {
				continue;
			}
			BlockPos centro = aldeano.blockPosition();
			BlockPos posCofre = buscar(mundo, centro, (pos) -> mundo.getBlockEntity(pos) instanceof ChestBlockEntity);
			if (posCofre == null) {
				continue;
			}
			Container cofre = (Container) mundo.getBlockEntity(posCofre);
			if (entrada.getValue() == Oficio.FUNDIDOR) {
				fundir(mundo, centro, cofre, posCofre);
			} else if (entrada.getValue() == Oficio.ARTESANO) {
				fabricar(mundo, cofre, posCofre);
			} else if (entrada.getValue() == Oficio.CONSTRUCTOR) {
				construir(mundo, cofre);
			} else {
				recoger(mundo, centro, entrada.getValue(), cofre, posCofre);
			}
		}
	}

	/** Convierte 9 materiales en un bloque de los que usa la estatua. */
	private static void fabricar(ServerLevel mundo, Container cofre, BlockPos posCofre) {
		Item[][] recetas = {
			{ Items.GOLD_INGOT, Items.GOLD_BLOCK },
			{ Items.DIAMOND, Items.DIAMOND_BLOCK },
			{ Items.EMERALD, Items.EMERALD_BLOCK },
			{ Items.REDSTONE, Items.REDSTONE_BLOCK },
			{ Items.COAL, Items.COAL_BLOCK },
		};
		for (Item[] receta : recetas) {
			if (contar(cofre, receta[0]) >= 9) {
				sacar(cofre, receta[0], 9);
				guardar(mundo, posCofre, cofre, new ItemStack(receta[1]));
				return;
			}
		}
	}

	private static int contar(Container cofre, Item objeto) {
		int total = 0;
		for (int i = 0; i < cofre.getContainerSize(); i++) {
			if (cofre.getItem(i).getItem() == objeto) {
				total += cofre.getItem(i).getCount();
			}
		}
		return total;
	}

	private static void sacar(Container cofre, Item objeto, int cantidad) {
		for (int i = 0; i < cofre.getContainerSize() && cantidad > 0; i++) {
			ItemStack pila = cofre.getItem(i);
			if (pila.getItem() == objeto) {
				int quitar = Math.min(cantidad, pila.getCount());
				pila.shrink(quitar);
				cantidad -= quitar;
			}
		}
		cofre.setChanged();
	}

	/** Coloca el siguiente bloque que falte, de abajo arriba. */
	private static void construir(ServerLevel mundo, Container cofre) {
		if (mundo != mundoObra) {
			return;
		}
		for (int y = 0; y < PLANO.length; y++) {
			String fila = PLANO[PLANO.length - 1 - y];
			for (int x = 0; x < fila.length(); x++) {
				Block bloque = switch (fila.charAt(x)) {
					case 'O' -> Blocks.GOLD_BLOCK;
					case 'D' -> Blocks.DIAMOND_BLOCK;
					case 'E' -> Blocks.EMERALD_BLOCK;
					case 'R' -> Blocks.REDSTONE_BLOCK;
					case 'C' -> Blocks.COAL_BLOCK;
					default -> null;
				};
				if (bloque == null) {
					continue;
				}
				for (int z = 0; z < FONDO; z++) {
					BlockPos pos = obra.offset(x, y, z);
					if (mundo.getBlockState(pos).isAir() && contar(cofre, bloque.asItem()) > 0) {
						sacar(cofre, bloque.asItem(), 1);
						mundo.setBlockAndUpdate(pos, bloque.defaultBlockState());
						return;
					}
				}
			}
		}
	}

	private interface Filtro {
		boolean vale(BlockPos pos);
	}

	private static BlockPos buscar(ServerLevel mundo, BlockPos centro, Filtro filtro) {
		BlockPos mejor = null;
		double distancia = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(centro.offset(-RADIO, -RADIO, -RADIO), centro.offset(RADIO, RADIO, RADIO))) {
			double d = pos.distSqr(centro);
			if (d < distancia && filtro.vale(pos)) {
				mejor = pos.immutable();
				distancia = d;
			}
		}
		return mejor;
	}

	private static void recoger(ServerLevel mundo, BlockPos centro, Oficio oficio, Container cofre, BlockPos posCofre) {
		BlockPos objetivo = buscar(mundo, centro, pos -> {
			BlockState estado = mundo.getBlockState(pos);
			String nombre = estado.getBlock().getDescriptionId();
			return switch (oficio) {
				case MINERO -> nombre.endsWith("_ore");
				case LENADOR -> nombre.endsWith("_log");
				case GRANJERO -> estado.getBlock() instanceof CropBlock cultivo && cultivo.isMaxAge(estado);
				default -> false;
			};
		});
		if (objetivo == null) {
			return;
		}
		BlockState estado = mundo.getBlockState(objetivo);
		// Rompe el bloque soltando su botin y recoge lo que haya caido alli.
		mundo.destroyBlock(objetivo, true);
		if (estado.getBlock() instanceof CropBlock cultivo) {
			mundo.setBlockAndUpdate(objetivo, cultivo.getStateForAge(0));
		}
		for (ItemEntity caido : mundo.getEntitiesOfClass(ItemEntity.class, new AABB(objetivo).inflate(1.0))) {
			ItemStack pila = caido.getItem().copy();
			caido.discard();
			guardar(mundo, posCofre, cofre, pila);
		}
	}

	/** Mete en el cofre; lo que no quepa cae encima. */
	private static void guardar(ServerLevel mundo, BlockPos posCofre, Container cofre, ItemStack pila) {
		for (int i = 0; i < cofre.getContainerSize() && !pila.isEmpty(); i++) {
			ItemStack hueco = cofre.getItem(i);
			if (hueco.isEmpty()) {
				cofre.setItem(i, pila.copy());
				pila.setCount(0);
			} else if (ItemStack.isSameItemSameComponents(hueco, pila)) {
				int cabe = Math.min(pila.getCount(), hueco.getMaxStackSize() - hueco.getCount());
				hueco.grow(cabe);
				pila.shrink(cabe);
			}
		}
		cofre.setChanged();
		if (!pila.isEmpty()) {
			Block.popResource(mundo, posCofre.above(), pila);
		}
	}

	/** Pasa mineral en bruto y carbon del cofre al horno, y los lingotes de vuelta. */
	private static void fundir(ServerLevel mundo, BlockPos centro, Container cofre, BlockPos posCofre) {
		BlockPos posHorno = buscar(mundo, centro, pos -> mundo.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity);
		if (posHorno == null) {
			return;
		}
		Container horno = (Container) mundo.getBlockEntity(posHorno);
		ItemStack salida = horno.getItem(2);
		if (!salida.isEmpty()) {
			horno.setItem(2, ItemStack.EMPTY);
			guardar(mundo, posCofre, cofre, salida);
		}
		for (int i = 0; i < cofre.getContainerSize(); i++) {
			ItemStack pila = cofre.getItem(i);
			if (pila.isEmpty()) {
				continue;
			}
			int destino;
			if (pila.getItem() == Items.RAW_IRON || pila.getItem() == Items.RAW_GOLD || pila.getItem() == Items.RAW_COPPER) {
				destino = 0;
			} else if (pila.getItem() == Items.COAL || pila.getItem() == Items.CHARCOAL) {
				destino = 1;
			} else {
				continue;
			}
			if (horno.getItem(destino).isEmpty()) {
				horno.setItem(destino, pila.copy());
				cofre.setItem(i, ItemStack.EMPTY);
			}
		}
		horno.setChanged();
		cofre.setChanged();
	}
}
