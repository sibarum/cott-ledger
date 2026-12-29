package sibarum.cott.ledger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** A Z3 that runs beside this, as a program of its own. It is asked one thing after the other, and each starts from nothing. */
final class Z3 implements AutoCloseable {

    /** What Z3 says of some lines together. {@code UNKNOWN} is never taken for either of the others. */
    enum Told { POSSIBLE, IMPOSSIBLE, UNKNOWN }

    private static final String END = "that was all";
    private static final String OTHER = "(check-sat-using (then simplify propagate-values solve-eqs purify-arith qfnra-nlsat))";

    private final Path program;
    private final int millis;
    private Process process;
    private Writer in;
    private BufferedReader out;

    Z3(Path program, int millis) {
        this.program = program;
        this.millis = millis;
    }

    Told ask(Smt smt) {
        return ask(smt.text());
    }

    Told ask(String text) {
        Told told = ask(text, "(check-sat)");
        return told == Told.UNKNOWN && !text.contains("Int") && !text.contains("is_int") ? ask(text, OTHER) : told;
    }

    private Told ask(String text, String check) {
        try {
            if (process == null || !process.isAlive()) {
                process = new ProcessBuilder(program.toString(), "-in").redirectErrorStream(true).start();
                in = process.outputWriter(StandardCharsets.UTF_8);
                out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            }
            in.write("(reset)\n(set-option :timeout " + millis + ")\n" + text + check + "\n(echo \"" + END + "\")\n");
            in.flush();
            BufferedReader from = out;
            CompletableFuture<String> answer = CompletableFuture.supplyAsync(() -> answer(from));
            // It does not always stop in time by itself.
            String said = answer.get(millis * 3L + 2000, TimeUnit.MILLISECONDS);
            if (said.contains("error")) {
                throw new IllegalStateException(said + "\n" + text);
            }
            return said.strip().equals("sat") ? Told.POSSIBLE : said.strip().equals("unsat") ? Told.IMPOSSIBLE : Told.UNKNOWN;
        } catch (TimeoutException _) {
            close();
            return Told.UNKNOWN;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    private static String answer(BufferedReader from) {
        StringBuilder all = new StringBuilder();
        try {
            for (String line = from.readLine(); line != null; line = from.readLine()) {
                if (line.equals(END)) {
                    return all.toString();
                }
                all.append(line).append('\n');
            }
        } catch (IOException _) {
            // It was stopped.
        }
        return all.append("unknown").toString();
    }

    @Override
    public void close() {
        if (process != null) {
            process.destroyForcibly();
            process = null;
        }
    }
}
