// Summarises PIT mutation testing results: mutation score per class, then the surviving
// and uncovered mutants by file and line. Single file, JDK 17+, no dependencies.
//
// Usage: java PitSummary.java <repo-root | mutations.xml> [--format md|json] [--limit N]
//
// Finds mutations.xml under target/pit-reports or build/reports/pitest. With timestamped
// report folders it keeps the newest report per module.

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public class PitSummary {

    static final List<String> REPORT_DIRS = List.of("target/pit-reports", "build/reports/pitest");
    // PIT counts these as detected: the test run noticed the mutant one way or another.
    static final Set<String> KILLED = Set.of("KILLED", "TIMED_OUT", "MEMORY_ERROR", "RUN_ERROR");
    // Mutants that could not be loaded; PIT leaves them out of the score too.
    static final Set<String> IGNORED = Set.of("NON_VIABLE");

    record Mutant(String status, String clazz, String file, String method, int line, String description) {}

    public static void main(String[] args) throws Exception {
        String path = null, format = "md";
        int limit = 30;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--format" -> format = args[++i];
                case "--limit" -> limit = Integer.parseInt(args[++i]);
                default -> path = args[i];
            }
        }
        if (path == null) {
            System.err.println("Usage: java PitSummary.java <repo-root | mutations.xml> [--format md|json] [--limit N]");
            System.exit(2);
        }
        List<Path> reports = findReports(Path.of(path));
        if (reports.isEmpty()) {
            System.err.println("No mutations.xml found under " + path + ". Run PIT with outputFormats XML first "
                    + "(see references/mutation-testing.md).");
            System.exit(1);
        }
        Map<String, Object> summary = summarise(parse(reports), limit);
        if (format.equals("json")) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("reports", reports.stream().map(Path::toString).toList());
            out.putAll(summary);
            System.out.println(Json.write(out));
        } else {
            System.out.print(markdown(summary, reports));
        }
    }

    static List<Path> findReports(Path start) throws IOException {
        if (Files.isRegularFile(start)) return List.of(start);
        if (!Files.isDirectory(start)) return List.of();
        Map<String, Path> newestPerModule = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(start)) {
            for (Path p : walk.filter(f -> f.getFileName().toString().equals("mutations.xml")).toList()) {
                String rel = start.relativize(p).toString().replace('\\', '/');
                if (rel.contains("/.git/") || REPORT_DIRS.stream().noneMatch(rel::contains)) continue;
                String module = rel.split("/target/|/build/|^target/|^build/")[0];
                Path current = newestPerModule.get(module);
                if (current == null || Files.getLastModifiedTime(p).compareTo(Files.getLastModifiedTime(current)) > 0) {
                    newestPerModule.put(module, p);
                }
            }
        }
        return new ArrayList<>(newestPerModule.values());
    }

    static List<Mutant> parse(List<Path> files) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        List<Mutant> mutants = new ArrayList<>();
        for (Path f : files) {
            NodeList nodes = factory.newDocumentBuilder().parse(f.toFile()).getElementsByTagName("mutation");
            for (int i = 0; i < nodes.getLength(); i++) {
                Element m = (Element) nodes.item(i);
                String line = text(m, "lineNumber");
                mutants.add(new Mutant(m.getAttribute("status"), text(m, "mutatedClass"), text(m, "sourceFile"),
                        text(m, "mutatedMethod"), line.isEmpty() ? 0 : Integer.parseInt(line), text(m, "description")));
            }
        }
        return mutants;
    }

    static String text(Element parent, String tag) {
        NodeList n = parent.getElementsByTagName(tag);
        return n.getLength() == 0 ? "" : n.item(0).getTextContent().strip();
    }

    static Map<String, Object> summarise(List<Mutant> mutants, int limit) {
        Map<String, int[]> perClass = new LinkedHashMap<>();   // killed, survived, no coverage
        List<Mutant> gaps = new ArrayList<>();
        for (Mutant m : mutants) {
            if (IGNORED.contains(m.status())) continue;
            int[] c = perClass.computeIfAbsent(m.clazz(), k -> new int[3]);
            if (KILLED.contains(m.status())) c[0]++;
            else if (m.status().equals("NO_COVERAGE")) { c[2]++; gaps.add(m); }
            else { c[1]++; gaps.add(m); }
        }
        List<Map<String, Object>> classes = new ArrayList<>();
        int killed = 0, survived = 0, noCoverage = 0;
        for (var e : perClass.entrySet()) {
            int[] c = e.getValue();
            int total = c[0] + c[1] + c[2];
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("class", e.getKey());
            row.put("killed", c[0]);
            row.put("survived", c[1]);
            row.put("no_coverage", c[2]);
            row.put("total", total);
            row.put("score", percent(c[0], total));
            classes.add(row);
            killed += c[0]; survived += c[1]; noCoverage += c[2];
        }
        classes.sort(Comparator.comparingDouble((Map<String, Object> r) -> r.get("score") == null ? 101 : (double) r.get("score"))
                .thenComparing(r -> (String) r.get("class")));
        gaps.sort(Comparator.comparing((Mutant m) -> !m.status().equals("SURVIVED"))
                .thenComparing(Mutant::clazz).thenComparingInt(Mutant::line));
        int total = killed + survived + noCoverage;
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("mutation_score", percent(killed, total));
        s.put("killed", killed);
        s.put("survived", survived);
        s.put("no_coverage", noCoverage);
        s.put("total", total);
        s.put("classes", classes);
        s.put("gaps", gaps.stream().limit(limit).map(m -> {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("status", m.status());
            g.put("class", m.clazz());
            g.put("file", m.file());
            g.put("method", m.method());
            g.put("line", m.line());
            g.put("description", m.description());
            return g;
        }).collect(Collectors.toList()));
        s.put("gaps_total", gaps.size());
        return s;
    }

    static Double percent(int part, int total) {
        return total == 0 ? null : Math.round(1000.0 * part / total) / 10.0;
    }

    @SuppressWarnings("unchecked")
    static String markdown(Map<String, Object> s, List<Path> reports) {
        StringBuilder out = new StringBuilder("# PIT summary\n\n");
        out.append("Reports: ").append(reports.stream().map(Path::toString).collect(Collectors.joining(", "))).append("\n\n");
        out.append("**Mutation score: ").append(pct(s.get("mutation_score"))).append("** (")
                .append(s.get("killed")).append(" killed / ").append(s.get("total")).append(" mutants; ")
                .append(s.get("survived")).append(" survived, ").append(s.get("no_coverage")).append(" not covered)\n\n");
        out.append("| Class | Score | Killed | Survived | No coverage |\n|---|---|---|---|---|\n");
        for (var c : (List<Map<String, Object>>) s.get("classes")) {
            out.append("| ").append(c.get("class")).append(" | ").append(pct(c.get("score"))).append(" | ")
                    .append(c.get("killed")).append(" | ").append(c.get("survived")).append(" | ").append(c.get("no_coverage")).append(" |\n");
        }
        var gaps = (List<Map<String, Object>>) s.get("gaps");
        out.append("\n## Mutants to address (").append(gaps.size()).append(" of ").append(s.get("gaps_total")).append(")\n\n");
        for (var g : gaps) {
            out.append("- ").append(g.get("status")).append(' ').append(g.get("file")).append(':').append(g.get("line"))
                    .append(" in ").append(g.get("method")).append("(): ").append(g.get("description")).append('\n');
        }
        return out.toString();
    }

    static String pct(Object score) {
        return score == null ? "n/a" : score + "%";
    }

    /** Minimal JSON writer for maps, lists, strings, numbers, booleans and null. */
    static final class Json {
        static String write(Object o) {
            StringBuilder sb = new StringBuilder();
            write(o, sb, 0);
            return sb.toString();
        }

        private static void write(Object o, StringBuilder sb, int indent) {
            String pad = "  ".repeat(indent + 1), end = "  ".repeat(indent);
            if (o == null) sb.append("null");
            else if (o instanceof String str) quote(str, sb);
            else if (o instanceof Number || o instanceof Boolean) sb.append(o);
            else if (o instanceof Map<?, ?> map) {
                if (map.isEmpty()) { sb.append("{}"); return; }
                sb.append("{\n");
                int i = 0;
                for (var e : map.entrySet()) {
                    sb.append(pad);
                    quote(String.valueOf(e.getKey()), sb);
                    sb.append(": ");
                    write(e.getValue(), sb, indent + 1);
                    sb.append(++i < map.size() ? ",\n" : "\n");
                }
                sb.append(end).append('}');
            } else if (o instanceof List<?> list) {
                if (list.isEmpty()) { sb.append("[]"); return; }
                sb.append("[\n");
                for (int i = 0; i < list.size(); i++) {
                    sb.append(pad);
                    write(list.get(i), sb, indent + 1);
                    sb.append(i + 1 < list.size() ? ",\n" : "\n");
                }
                sb.append(end).append(']');
            } else quote(o.toString(), sb);
        }

        private static void quote(String s, StringBuilder sb) {
            sb.append('"');
            for (char c : s.toCharArray()) {
                switch (c) {
                    case '"' -> sb.append("\\\"");
                    case '\\' -> sb.append("\\\\");
                    case '\n' -> sb.append("\\n");
                    case '\r' -> sb.append("\\r");
                    case '\t' -> sb.append("\\t");
                    default -> {
                        if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                        else sb.append(c);
                    }
                }
            }
            sb.append('"');
        }
    }
}
