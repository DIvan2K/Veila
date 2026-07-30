package su.divan2000.veila.client.gl;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.Resource;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public final class ResourceUtil {

    private ResourceUtil() {
    }

    public static String load(String path) {

        Identifier id = new Identifier("veila", path);

        try {
            Resource resource = MinecraftClient.getInstance()
                    .getResourceManager()
                    .getResource(id)
                    .orElseThrow();

            try (InputStream in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }

        } catch (IOException e) {
            throw new RuntimeException("Cannot load shader " + id, e);
        }
    }
}