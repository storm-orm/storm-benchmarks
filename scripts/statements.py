#!/usr/bin/env python3
"""Writes statements/<library>.sql: the SQL that one call of every workload sends, read from the statement log.

Usage: statements.py <PostgreSQL log> <output directory>

The statements are laid out in lines and are otherwise as PostgreSQL logged them, except that parameters are written
as question marks, a long list of parameters or rows is cut short with the number that is left out, and a statement
that is repeated is written once with the number of times. Where the calls of a workload differ, the file has the one
with the most statements, and of those the one with the longest text.
"""
import re
import sys
from pathlib import Path

LOGGED = re.compile(r"LOG:  (?:statement|execute [^:]*): (.*)")
# The driver sends this when the pool opens a connection, which can happen during a call.
CONNECTING = "SET application_name = "
MARKER = re.compile(r"SELECT 'call (?:(\S+) (\w+)|end)'")
CLAUSES = re.compile(
    r"(?<! left)(?<! inner)(?<! outer) (?=(?:from|where|order by|limit|fetch (?:first|next)|values|set|returning"
    r"|(?:left (?:outer )?|inner )?join)\b)", re.IGNORECASE)


def calls(log):
    """The statements of every call, by library and workload."""
    result, call, statement = {}, None, None
    for line in log.split("\n"):
        logged = LOGGED.match(line)
        if logged:
            statement = None
            marker = MARKER.match(logged.group(1))
            if marker:
                call = None
                if marker.group(1):
                    call = []
                    result.setdefault(marker.group(1), {}).setdefault(marker.group(2), []).append(call)
            elif call is not None and not logged.group(1).startswith(CONNECTING):
                statement = [logged.group(1)]
                call.append(statement)
        elif line.startswith("\t") and statement is not None:
            statement.append(line[1:])
        else:
            statement = None
    return {library: {workload: [[" ".join(" ".join(lines).split()) for lines in one] for one in every]
                      for workload, every in workloads.items()} for library, workloads in result.items()}


def shorten(sql):
    """Writes parameters as question marks, and cuts long lists of them short."""
    sql = re.sub(r"\$\d+", "?", sql)
    row = r"\((?:[^()]|\([^()]*\))*\)"

    def rows(match):
        return f"{match.group(1)}, … {len(re.findall(row, match.group(2)))} more"

    sql = re.sub(rf"(?<=values )({row})((?:, {row})+)", rows, sql, flags=re.IGNORECASE)
    return re.sub(r"\(\?((?:, \?){7,})\)", lambda match: f"(?, … {match.group(1).count('?')} more)", sql)


def layout(sql, indent=""):
    """Starts every clause on a line of its own, and indents a subquery."""
    parts, start, position = [], 0, 0
    while position < len(sql):
        if sql[position] == "(":
            end, depth = position + 1, 1
            while depth:
                depth += {"(": 1, ")": -1}.get(sql[end], 0)
                end += 1
            inner = sql[position + 1:end - 1].strip()
            if inner.lower().startswith("select "):
                parts += [(sql[start:position], True), (f"(\n{layout(inner, indent + '  ')}\n{indent})", False)]
            else:
                parts += [(sql[start:position], True), (sql[position:end], False)]
            start = position = end
        else:
            position += 1
    parts.append((sql[start:], True))
    return indent + "".join(CLAUSES.sub(f"\n{indent}", text) if clauses else text for text, clauses in parts)


def write(call):
    """One call as text: every statement once, with the number of times it is repeated in a row."""
    result = []
    for sql in call:
        if result and result[-1][0] == sql:
            result[-1][1] += 1
        else:
            result.append([sql, 1])
    return "\n\n".join((f"-- {times} times\n" if times > 1 else "") + layout(shorten(sql)) for sql, times in result)


def main():
    log, output = Path(sys.argv[1]).read_text(errors="replace"), Path(sys.argv[2])
    output.mkdir(exist_ok=True)
    for library, workloads in calls(log).items():
        text = [f"-- workload: {re.sub('100$', '', workload)}\n"
                + write(max(every, key=lambda call: (len(call), sum(map(len, call)))))
                for workload, every in workloads.items()]
        (output / f"{library}.sql").write_text("\n\n".join(text) + "\n")
        print(f"{library}: {len(workloads)} workloads")


if __name__ == "__main__":
    main()
