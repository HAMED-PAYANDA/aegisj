package io.aegisj;

import java.nio.file.Files;
import java.nio.file.Path;

import io.aegisj.config.ProxyConfig;
import io.aegisj.core.ReverseProxyServer;

public final class AegisMain {
    public static void main(String[] args) throws Exception {
        Path configPath = (args.length > 0) ? Path.of(args[0]) : Path.of("config/aegis.properties");
        ProxyConfig config = Files.exists(configPath)
                ? ProxyConfig.load(configPath)
                : ProxyConfig.defaults();

        new ReverseProxyServer(config).start();
    }
}