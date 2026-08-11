package su.divan2000.veila.client.simulation;

public record FogBlockProperties(
        boolean solid,
        int sign,
        int magnitude
) {
    public static final FogBlockProperties DEFAULT = new FogBlockProperties(false, 0, 0);

    public FogBlockProperties {
        if (sign < -1 || sign > 1) {
            throw new IllegalArgumentException("sign must be -1, 0, or 1");
        }
        if (magnitude < 0 || magnitude > 63) {
            throw new IllegalArgumentException("magnitude must be 0-63");
        }
    }

    /**
     * Упаковывает свойства в один байт:
     * Бит 7: solid (1 = solid)
     * Бит 6: sign (0 = source/neutral, 1 = absorber)
     * Биты 0-5: magnitude (0-63)
     */
    public byte pack() {
        int packed = 0;

        if (solid) {
            packed |= 0b10000000;
        }

        if (sign < 0) {
            packed |= 0b01000000;
        }

        packed |= (magnitude & 0b00111111);

        return (byte) packed;
    }

    public static FogBlockProperties unpack(byte packed) {
        boolean solid = (packed & 0b10000000) != 0;
        boolean isAbsorber = (packed & 0b01000000) != 0;
        int magnitude = packed & 0b00111111;
        int sign = isAbsorber ? -1 : (magnitude > 0 ? 1 : 0);

        return new FogBlockProperties(solid, sign, magnitude);
    }
}