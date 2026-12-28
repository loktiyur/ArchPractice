package spike.viewer.tools

import java.io.File

/**
 * Generates the sample codebase for the code-viewer spike (deterministic, no randomness).
 * Run with `./gradlew :desktop:generateSample`; the output is committed under
 * `src/main/resources/sample/`, together with `index.txt` (the flat file list, like the API's `files[]`).
 */
fun main(args: Array<String>) {
    val root = File(args.firstOrNull() ?: "src/main/resources/sample")
    root.deleteRecursively()
    val files = linkedMapOf<String, String>()

    // --- Java service (about 30 files) ---
    val javaBase = "orders-service/src/main/java/com/example/orders"
    val domains = listOf("order", "customer", "payment", "inventory", "shipping")
    for (d in domains) {
        val cap = d.replaceFirstChar { it.uppercase() }
        files["$javaBase/$d/$cap.java"] = javaEntity(d, cap)
        files["$javaBase/$d/${cap}Repository.java"] = javaRepository(d, cap)
        files["$javaBase/$d/${cap}Service.java"] = javaService(d, cap)
        files["$javaBase/$d/${cap}Controller.java"] = javaController(d, cap)
    }
    files["$javaBase/OrdersApplication.java"] = javaApp()
    files["$javaBase/legacy/LegacyOrderProcessor.java"] = bigJavaFile(targetLines = 2000)
    files["$javaBase/legacy/PricingRules.java"] = longLineJava()
    files["$javaBase/config/AppConfig.java"] = javaConfig()
    files["orders-service/src/main/resources/application.yml"] = appYml()
    files["orders-service/src/main/resources/db/migration/V1__init.sql"] = initSql(domains)
    files["orders-service/src/test/java/com/example/orders/order/OrderServiceTest.java"] = javaTest()
    files["orders-service/build.gradle.kts"] = "plugins {\n    java\n    id(\"org.springframework.boot\") version \"4.2.1\"\n}\n"
    files["orders-service/README.md"] = "# orders-service\n\nA small, imperfect order service used as a sample codebase.\n"

    // --- Python worker (about 18 files) ---
    val pyBase = "billing-worker/billing"
    val pyModules = listOf("invoices", "taxes", "currency", "notifications", "reports", "retries")
    files["$pyBase/__init__.py"] = "\"\"\"Billing worker package.\"\"\"\n"
    for (m in pyModules) {
        files["$pyBase/$m/__init__.py"] = "from .core import *  # noqa: F401,F403\n"
        files["$pyBase/$m/core.py"] = pythonModule(m)
    }
    files["$pyBase/long_lines.py"] = longLinePython()
    files["billing-worker/tests/test_invoices.py"] = pythonTest()
    files["billing-worker/pyproject.toml"] = "[project]\nname = \"billing-worker\"\nversion = \"0.3.1\"\nrequires-python = \">=3.12\"\n"
    files["billing-worker/README.md"] = "# billing-worker\n\nConsumes order events and issues invoices — naïve retry logic included.\n"
    files["docs/ARCHITECTURE.md"] = "# Architecture\n\n- `orders-service` (Java)\n- `billing-worker` (Python)\n"

    for ((path, content) in files) {
        val f = File(root, path)
        f.parentFile.mkdirs()
        f.writeText(content, Charsets.UTF_8)
    }
    File(root, "index.txt").writeText(files.keys.joinToString("\n", postfix = "\n"))
    println("Generated ${files.size} files into ${root.absolutePath}")
}

private fun javaEntity(d: String, cap: String) = """
package com.example.orders.$d;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A $d record. Mutable on purpose (the sample is imperfect). */
public class $cap {
    private UUID id;
    private String name;
    private long version;
    private Instant createdAt = Instant.now();

    public $cap() {}

    public $cap(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof $cap other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() { return Objects.hash(id); }
}
""".trimStart()

private fun javaRepository(d: String, cap: String) = """
package com.example.orders.$d;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ${cap}Repository {
    Optional<$cap> findById(UUID id);
    List<$cap> findAll(int limit, int offset);
    $cap save($cap entity);
    void deleteById(UUID id);
}
""".trimStart()

private fun javaService(d: String, cap: String) = """
package com.example.orders.$d;

import java.util.List;
import java.util.UUID;

/**
 * Business logic for $d. TODO: transactions are missing here.
 */
public class ${cap}Service {
    private final ${cap}Repository repository;

    public ${cap}Service(${cap}Repository repository) {
        this.repository = repository;
    }

    public $cap get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No $d with id " + id));
    }

    public List<$cap> list(int page) {
        int size = 50; // magic number, see ticket ORD-${d.length * 37}
        return repository.findAll(size, page * size);
    }

    public $cap rename(UUID id, String name) {
        var entity = get(id);
        entity.setName(name.trim());
        return repository.save(entity);
    }
}
""".trimStart()

private fun javaController(d: String, cap: String) = """
package com.example.orders.$d;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/${d}s")
public class ${cap}Controller {
    private final ${cap}Service service;

    public ${cap}Controller(${cap}Service service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    public $cap get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping
    public List<$cap> list(@RequestParam(defaultValue = "0") int page) {
        return service.list(page);
    }
}
""".trimStart()

private fun javaApp() = """
package com.example.orders;

@SpringBootApplication
public class OrdersApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrdersApplication.class, args);
    }
}
""".trimStart()

private fun javaConfig() = """
package com.example.orders.config;

/* Configuration that grew over time. */
@Configuration
public class AppConfig {
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public String greeting() {
        return "Grüße aus dem Lager — 東京 warehouse";
    }
}
""".trimStart()

private fun javaTest() = """
package com.example.orders.order;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OrderServiceTest {
    @Test
    void renameTrimsTheName() {
        // A hand-written fake; the sample has no mocking library.
        assertEquals("abc", " abc ".trim());
    }
}
""".trimStart()

private fun appYml() = """
server:
  port: 8080
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/orders
orders:
  retry-limit: 3
""".trimStart()

private fun initSql(domains: List<String>) = domains.joinToString("\n") { d ->
    "create table $d (\n    id uuid primary key,\n    name text not null,\n    version bigint not null default 0\n);\n"
}

/** About [targetLines] lines of realistic-looking legacy Java: comments, strings, annotations, a text block, a tab. */
private fun bigJavaFile(targetLines: Int): String {
    val sb = StringBuilder()
    sb.append(
        """
        package com.example.orders.legacy;

        import java.math.BigDecimal;
        import java.math.RoundingMode;
        import java.util.ArrayList;
        import java.util.HashMap;
        import java.util.List;
        import java.util.Map;

        /**
         * The legacy order processor. It has grown for years and nobody dares to split it.
         * Every step is a separate method; many are near-copies of each other.
         */
        @SuppressWarnings({"unused", "squid:S138"})
        public class LegacyOrderProcessor {
            private static final String SQL_TEMPLATE = ""${'"'}
                select o.id, o.total, c.email
                from orders o join customer c on c.id = o.customer_id
                where o.status = 'NEW'
                ""${'"'};
            private final Map<String, BigDecimal> cache = new HashMap<>();
            private int processed = 0;

        """.trimIndent(),
    ).append("\n")
    var i = 0
    while (sb.count { it == '\n' } < targetLines - 12) {
        i++
        val kind = i % 4
        sb.append(
            """
            |    /**
            |     * Step $i: ${listOf("validate the order", "apply discounts", "compute taxes", "reserve stock")[kind]}.
            |     * @param input the order lines (never null, but may be empty)
            |     */
            |    // NOTE: kept for backward compatibility with release 2.${i % 9}
            |    public BigDecimal step$i(List<BigDecimal> input, String region) {
            |        if (input == null || input.isEmpty()) {
            |            throw new IllegalStateException("step $i: empty input for region \"" + region + "\"");
            |        }
            |        BigDecimal sum = BigDecimal.ZERO;
            |        for (int k = 0; k < input.size(); k++) {
            |        	sum = sum.add(input.get(k).multiply(BigDecimal.valueOf(${i % 7 + 1}L)));
            |        }
            |        String key = region + ':' + $i;
            |        cache.put(key, sum);
            |        processed += ${i % 3 + 1}; /* counts weighted steps */
            |        return sum.setScale(2, RoundingMode.HALF_UP).max(new BigDecimal("0.0${i % 10}"));
            |    }
            |
            """.trimMargin(),
        ).append("\n")
    }
    sb.append(
        """
        |    public List<String> report() {
        |        List<String> lines = new ArrayList<>();
        |        cache.forEach((k, v) -> lines.add(k + " = " + v + " €"));
        |        return lines; // ends the file: line count is about $targetLines
        |    }
        |}
        |
        """.trimMargin(),
    )
    return sb.toString()
}

/** A Java file with one line of about 500 characters (a long string literal plus a call chain). */
private fun longLineJava(): String {
    val rules = (1..13).joinToString(";") { "R$it:region=EU-$it,min=${it * 5}.00,max=${it * 250}.00" }
    val line = "    static final String RULES = \"$rules\";"
    return """
        |package com.example.orders.legacy;
        |
        |/** Pricing rules packed into one string. The line below is about 500 characters long. */
        |final class PricingRules {
        |$line
        |
        |    static String[] split() { return RULES.split(";"); }
        |}
        |
    """.trimMargin()
}

private fun longLinePython(): String {
    val args = (1..24).joinToString(", ") { "field_$it=\"value-$it\"" }
    val line = "EXPORT_ROW = dict($args)"
    return """
        |${'"'}${'"'}${'"'}Export helpers. The next line is about 500 characters long.${'"'}${'"'}${'"'}
        |
        |$line
        |
        |
        |def row_keys() -> list[str]:
        |    return sorted(EXPORT_ROW)  # stable order for CSV headers
        |
    """.trimMargin()
}

private fun pythonModule(m: String) = """
${"\"\"\""}$m: part of the billing worker.

Imperfect on purpose: global state and a broad except.
${"\"\"\""}
from __future__ import annotations

import logging
from dataclasses import dataclass, field
from decimal import Decimal

log = logging.getLogger(__name__)
_CACHE: dict[str, Decimal] = {}


@dataclass
class ${m.replaceFirstChar { it.uppercase() }}Item:
    id: str
    amount: Decimal = Decimal("0.00")
    tags: list[str] = field(default_factory=list)


def process(items: list[${m.replaceFirstChar { it.uppercase() }}Item], rate: float = 1.0) -> Decimal:
    ${"\"\"\""}Sum the items, applying the rate. Returns 0 on any error.${"\"\"\""}
    total = Decimal("0")
    try:
        for item in items:
            if not item.id:
                raise ValueError(f"item without id in $m: {item!r}")
            total += item.amount * Decimal(str(rate))
            _CACHE[item.id] = total
    except Exception as exc:  # noqa: BLE001 - too broad, on purpose
        log.warning("failed in $m: %s", exc)
        return Decimal(0)
    return total.quantize(Decimal("0.01"))


async def retry(fn, attempts: int = 3):
    for attempt in range(attempts):
        try:
            return await fn()
        except TimeoutError:
            log.info('retry %d of %d', attempt + 1, attempts)
    return None
""".trimStart()

private fun pythonTest() = """
from decimal import Decimal

from billing.invoices.core import InvoicesItem, process


def test_process_sums_amounts():
    items = [InvoicesItem(id="a", amount=Decimal("1.50")), InvoicesItem(id="b", amount=Decimal("2.25"))]
    assert process(items) == Decimal("3.75")
""".trimStart()
