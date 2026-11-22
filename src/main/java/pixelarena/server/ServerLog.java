package pixelarena.server;

import java.io.Console;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

// 서버 터미널 로그: 시각과 함께 터미널 인코딩에 맞춰 출력한다. (네트워크로 보내지 않는다)
public final class ServerLog {

    private static final PrintStream OUT = new PrintStream(
            new FileOutputStream(FileDescriptor.out), true, terminalCharset());
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private ServerLog() {
    }

    private static Charset terminalCharset() {
        Console console = System.console();
        if (console != null) {
            return console.charset();
        }
        String enc = System.getProperty("stdout.encoding");
        return enc != null ? Charset.forName(enc) : Charset.defaultCharset();
    }

    public static void log(String format, Object... args) {
        String line = "[" + LocalTime.now().format(TIME) + "] " + String.format(format, args);
        synchronized (OUT) {
            OUT.println(line);
        }
    }
}
