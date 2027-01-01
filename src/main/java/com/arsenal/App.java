package com.arsenal;

import com.arsenal.repo.DataLoader;
import com.arsenal.service.ArsenalService;
import com.arsenal.web.ApiServer;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * 启动入口。
 *
 * <pre>
 *   java -jar arsenal-lab.jar [--port 8080] [--data ./data]
 * </pre>
 *
 * <p>{@code --data} 指向外部配表目录时，会优先读取目录里的 config.json / weapons.json /
 * attachments.json，缺的文件回退到 jar 内置配表——改数值不用重新打包。
 */
public final class App {

    public static void main(String[] args) throws Exception {
        int port = 8080;
        Path dataDir = null;
        Path webDir = null;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--port" -> port = Integer.parseInt(args[++i]);
                case "--data" -> dataDir = Path.of(args[++i]);
                case "--web" -> webDir = Path.of(args[++i]);
                case "--help", "-h" -> {
                    System.out.println("""
                            用法: java -jar arsenal-lab.jar [选项]
                              --port <端口>      监听端口（默认 8080，0 表示随机端口）
                              --data <目录>      外部配表目录（覆盖 jar 内置配表）
                              --web <目录>       外部前端资源目录（开发时免重新打包）
                            """);
                    return;
                }
                default -> {
                    System.err.println("未知参数: " + args[i]);
                    return;
                }
            }
        }

        DataLoader.LoadedData data = DataLoader.load(dataDir);
        ArsenalService service = new ArsenalService(data);
        ApiServer server = new ApiServer(port, service, webDir);
        server.start();

        System.out.println();
        System.out.println("  ARSENAL LAB · 枪械改装系统");
        System.out.println("  --------------------------------------------------");
        System.out.println("  武器 " + data.weapons().size() + " 把  /  配件 " + data.attachments().size()
                + " 个  /  属性 " + com.arsenal.core.Attribute.values().length + " 项  /  评分项 "
                + data.scoreConfig().items().size() + " 个");
        System.out.println("  配表来源: " + (dataDir == null ? "jar 内置 (classpath:/data)" : dataDir.toAbsolutePath()));
        System.out.println("  打开浏览器访问  http://localhost:" + server.port());
        System.out.println();

        CountDownLatch latch = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            latch.countDown();
        }));
        latch.await();
    }
}
