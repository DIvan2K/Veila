package su.divan2000.veila.client.simulation;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;

public final class FogBlockRegistry {

    private static final byte[] BLOCK_CACHE;
    private static final boolean[] BLOCK_CACHE_INITIALIZED;

    // Предвычисленное значение для waterlogged блоков (вода)
    private static final byte WATER_VALUE;

    static {
        int blockCount = Registries.BLOCK.size();
        BLOCK_CACHE = new byte[blockCount];
        BLOCK_CACHE_INITIALIZED = new boolean[blockCount];

        // Waterlogged блок всегда содержит воду
        WATER_VALUE = new FogBlockProperties(true, 1, 20).pack();
    }

    private FogBlockRegistry() {
    }

    public static byte getPackedProperties(BlockState state) {
        // СНАЧАЛА проверяем конкретно воду (waterlogged или обычный блок воды)
        Fluid fluid = state.getFluidState().getFluid();
        if (fluid == Fluids.WATER || fluid == Fluids.FLOWING_WATER) {
            return WATER_VALUE;
        }

        Block block = state.getBlock();
        int id = Registries.BLOCK.getRawId(block);

        if (BLOCK_CACHE_INITIALIZED[id]) {
            return BLOCK_CACHE[id];
        }

        byte packed = computePackedProperties(state);
        BLOCK_CACHE[id] = packed;
        BLOCK_CACHE_INITIALIZED[id] = true;

        return packed;
    }

    private static byte computePackedProperties(BlockState state) {
        Block block = state.getBlock();
        boolean solid = computeSolid(state);

        // Источники тумана (sign = +1)
        // WATER уже обработан в getPackedProperties
        if (block == Blocks.GRASS || block == Blocks.TALL_GRASS || block == Blocks.FERN) {
            return new FogBlockProperties(solid, 1, 50).pack();
        }
        if (block == Blocks.VINE) {
            return new FogBlockProperties(solid, 1, 45).pack();
        }

        if (block == Blocks.SOUL_CAMPFIRE || block == Blocks.SOUL_FIRE) {
            return new FogBlockProperties(solid, 1, 63).pack();
        }
        if (block == Blocks.SOUL_LANTERN) {
            return new FogBlockProperties(solid, 1, 31).pack();
        }
        if (block == Blocks.SOUL_TORCH || block == Blocks.SOUL_WALL_TORCH) {
            return new FogBlockProperties(solid, 1, 15).pack();
        }

        // Поглотители тумана (sign = -1)
        if (block == Blocks.LAVA) {
            return new FogBlockProperties(solid, -1, 50).pack();
        }
        if (block == Blocks.MAGMA_BLOCK) {
            return new FogBlockProperties(solid, -1, 40).pack();
        }
        if (block == Blocks.FIRE) {
            return new FogBlockProperties(solid, -1, 30).pack();
        }
        if (block == Blocks.CAMPFIRE) {
            return new FogBlockProperties(solid, -1, 63).pack();
        }
        if (block == Blocks.TORCH || block == Blocks.WALL_TORCH) {
            return new FogBlockProperties(solid, -1, 15).pack();
        }
        if (block == Blocks.LANTERN) {
            return new FogBlockProperties(solid, -1, 25).pack();
        }

        // Нейтральные блоки (sign = 0)
        return new FogBlockProperties(solid, 0, 0).pack();
    }

    @SuppressWarnings("deprecation")
    private static boolean computeSolid(BlockState state) {
        if (state.isAir()) return false;
        // Waterlogged уже обработан в getPackedProperties
        if (!state.getFluidState().isEmpty()) return true; // лава и другие жидкости
        if (state.isIn(BlockTags.LEAVES)) return false;
        if (state.getBlock() == Blocks.MANGROVE_ROOTS) return  false;
        return state.blocksMovement();
    }
}