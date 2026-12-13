#!/usr/bin/env python3
"""
Regenerates src/org/fog/smartparking/DashboardTemplate.java from
dashboard/dashboard_template.html.

Only needed if you edit the dashboard design. The generated Java class is
pure ASCII and splits the page into chunks below the JVM's 64 KB
string-constant limit, so it compiles in any IDE without extra resources.

    python scripts/build_dashboard_template.py
"""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "dashboard", "dashboard_template.html")
OUT = os.path.join(ROOT, "src", "org", "fog", "smartparking", "DashboardTemplate.java")
CHUNK = 12000  # characters per Java string constant


def java_literal(text):
    out = []
    for ch in text:
        if ch == "\\":
            out.append("\\\\")
        elif ch == '"':
            out.append('\\"')
        elif ch == "\n":
            out.append("\\n")
        elif ch == "\r":
            continue
        elif ch == "\t":
            out.append("\\t")
        elif ord(ch) < 32 or ord(ch) > 126:
            code = ord(ch)
            if code > 0xFFFF:  # encode as surrogate pair
                code -= 0x10000
                out.append("\\u%04x\\u%04x" % (0xD800 + (code >> 10), 0xDC00 + (code & 0x3FF)))
            else:
                out.append("\\u%04x" % code)
        else:
            out.append(ch)
    return "".join(out)


def main():
    with open(SRC, encoding="utf-8") as fh:
        html = fh.read()
    if "/*__SP_DATA__*/null" not in html:
        raise SystemExit("Template is missing the /*__SP_DATA__*/null placeholder")

    parts = [html[i:i + CHUNK] for i in range(0, len(html), CHUNK)]
    lines = [
        "package org.fog.smartparking;",
        "",
        "/**",
        " * GENERATED FILE - do not edit by hand.",
        " * Source: dashboard/dashboard_template.html",
        " * Rebuild: python scripts/build_dashboard_template.py",
        " */",
        "final class DashboardTemplate {",
        "",
        "    /** Placeholder in the page that is replaced with the results JSON. */",
        '    static final String DATA_PLACEHOLDER = "/*__SP_DATA__*/null";',
        "",
        "    private DashboardTemplate() { }",
        "",
        "    static String html() {",
        "        StringBuilder sb = new StringBuilder(%d);" % (len(html) + 1024),
    ]
    for i in range(len(parts)):
        lines.append("        sb.append(PART_%d);" % i)
    lines += ["        return sb.toString();", "    }", ""]
    for i, p in enumerate(parts):
        lines.append('    private static final String PART_%d = "%s";' % (i, java_literal(p)))
        lines.append("")
    lines.append("}")
    with open(OUT, "w", encoding="ascii", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")
    print("wrote", OUT, "(%d chunks)" % len(parts))


if __name__ == "__main__":
    main()
