#!/usr/bin/env python3
"""Counts the published lines-of-code figures for the benchmarks page.

Rule: non-blank, non-comment, non-import, non-package source lines. Queries = the benchmark
workload class, without the @Benchmark methods, which only hand the parameters of a run to the
queries, and without the checks of the set-up; Models = the entity or table definition files.
Result types shared by every implementation live in bench-common and appear in neither count.
Generated code (Storm's metamodel, jOOQ's table classes) is not in these files to begin with.

Usage: scripts/count_loc.py
"""
from pathlib import Path

QUERY_FILES = {
    "storm": "bench-storm/src/jmh/kotlin/st/orm/benchmarks/storm/StormBenchmark.kt",
    "ktorm": "bench-ktorm/src/jmh/kotlin/st/orm/benchmarks/ktorm/KtormBenchmark.kt",
    "hibernate": "bench-hibernate/src/jmh/java/st/orm/benchmarks/hibernate/HibernateBenchmark.java",
    "exposedDao": "bench-exposed-dao/src/jmh/kotlin/st/orm/benchmarks/exposeddao/ExposedDaoBenchmark.kt",
    "exposed": "bench-exposed/src/jmh/kotlin/st/orm/benchmarks/exposed/ExposedBenchmark.kt",
    "jooq": "bench-jooq/src/jmh/java/st/orm/benchmarks/jooq/JooqBenchmark.java",
    "jimmer": "bench-jimmer/src/jmh/java/st/orm/benchmarks/jimmer/JimmerBenchmark.java",
    "jdbc": "bench-jdbc/src/jmh/java/st/orm/benchmarks/jdbc/JdbcBenchmark.java",
}

MODEL_FILES = {
    "storm": ["bench-storm/src/main/kotlin/st/orm/benchmarks/storm/Entities.kt"],
    "jimmer": [
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/City.java",
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/Owner.java",
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/PetType.java",
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/Pet.java",
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/Visit.java",
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/Specialty.java",
        "bench-jimmer/src/main/java/st/orm/benchmarks/jimmer/Vet.java",
    ],
    "exposed": ["bench-exposed/src/main/kotlin/st/orm/benchmarks/exposed/Tables.kt"],
    "ktorm": ["bench-ktorm/src/main/kotlin/st/orm/benchmarks/ktorm/Tables.kt"],
    "exposedDao": ["bench-exposed-dao/src/main/kotlin/st/orm/benchmarks/exposeddao/Entities.kt"],
    "hibernate": [
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/City.java",
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/Owner.java",
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/PetType.java",
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/Pet.java",
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/Visit.java",
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/Specialty.java",
        "bench-hibernate/src/main/java/st/orm/benchmarks/hibernate/Vet.java",
    ],
}


def countable(path):
    lines, in_block = [], False
    for line in Path(path).read_text().splitlines():
        stripped = line.strip()
        if in_block:
            if "*/" in stripped:
                in_block = False
            continue
        if stripped.startswith("/*"):
            if "*/" not in stripped:
                in_block = True
            continue
        if not stripped or stripped.startswith("//") or stripped.startswith("*"):
            continue
        if stripped.startswith("import ") or stripped.startswith("package "):
            continue
        lines.append(line)
    return lines


def without_benchmark_methods(lines):
    """Drops each method annotated with @Benchmark: its lines up to the one that closes it."""
    kept, depth, inside = [], 0, False
    for line in lines:
        if line.strip() == "@Benchmark":
            inside, depth = True, 0
            continue
        if inside:
            depth += line.count("{") - line.count("}")
            inside = depth > 0
            continue
        kept.append(line)
    return kept


def without_checks(lines):
    """Drops each statement that checks a result: the lines from the call to Sanity up to its closing parenthesis."""
    kept, depth = [], 0
    for line in lines:
        if depth == 0 and "Sanity." not in line:
            kept.append(line)
            continue
        depth += line.count("(") - line.count(")")
    return kept


def main():
    print(f"{'library':11} {'queries':>7} {'model':>6}")
    for library, query_file in QUERY_FILES.items():
        queries = len(without_checks(without_benchmark_methods(countable(query_file))))
        model = sum(len(countable(path)) for path in MODEL_FILES.get(library, []))
        print(f"{library:11} {queries:7} {model if library in MODEL_FILES else '-':>6}")


if __name__ == "__main__":
    main()
