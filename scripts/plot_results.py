#!/usr/bin/env python3
"""
Publication-quality figures from results-parking/summary.csv.

    python scripts/plot_results.py                 # reads results-parking/summary.csv
    python scripts/plot_results.py path/to/summary.csv --topology 4x3x6

Writes PNG + PDF figures into results/figures/ (needs matplotlib).
"""
import argparse
import csv
import os
import sys

try:
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
except ImportError:
    sys.exit("matplotlib is required:  pip install matplotlib")

ORDER = ["CLOUD_ONLY", "FOG_HIERARCHICAL", "EDGEWARDS"]
LABEL = {"CLOUD_ONLY": "Cloud-only", "FOG_HIERARCHICAL": "Fog hierarchical", "EDGEWARDS": "Edge-ward"}
COLOR = {"CLOUD_ONLY": "#5B6C9A", "FOG_HIERARCHICAL": "#1A9E8F", "EDGEWARDS": "#D98E04"}


def num(v):
    try:
        return float(v)
    except (TypeError, ValueError):
        return float("nan")


def load(path, topology):
    with open(path, newline="") as fh:
        rows = list(csv.DictReader(fh))
    if not rows:
        sys.exit("No rows in " + path)
    topology = topology or rows[-1]["topology"]
    rows = [r for r in rows if r["topology"] == topology]
    rows.sort(key=lambda r: ORDER.index(r["mode"]) if r["mode"] in ORDER else 99)
    return rows, topology


def bar(ax, rows, field, title, unit):
    modes = [r["mode"] for r in rows]
    vals = [num(r[field]) for r in rows]
    bars = ax.bar([LABEL.get(m, m) for m in modes], vals,
                  color=[COLOR.get(m, "#888") for m in modes], width=0.6)
    ax.set_title(title, fontsize=11, fontweight="bold", loc="left")
    ax.set_ylabel(unit)
    ax.spines[["top", "right"]].set_visible(False)
    ax.grid(axis="y", alpha=0.25)
    for b, v in zip(bars, vals):
        ax.annotate(f"{v:,.2f}", (b.get_x() + b.get_width() / 2, b.get_height()),
                    ha="center", va="bottom", fontsize=8, xytext=(0, 2), textcoords="offset points")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("csv", nargs="?", default="results-parking/summary.csv")
    ap.add_argument("--topology", default=None)
    a = ap.parse_args()

    rows, topo = load(a.csv, a.topology)
    out = os.path.join(os.path.dirname(a.csv) or ".", "figures")
    os.makedirs(out, exist_ok=True)

    plt.rcParams.update({"font.family": "DejaVu Sans", "font.size": 9})
    fig, axes = plt.subplots(2, 3, figsize=(13, 7))
    bar(axes[0][0], rows, "guidanceLoopMs", "Bay guidance loop latency", "ms")
    bar(axes[0][1], rows, "gateLoopMs", "Gate access loop latency", "ms")
    bar(axes[0][2], rows, "syncLoopMs", "Fog to cloud sync latency", "ms")
    bar(axes[1][0], rows, "energyTotalJ", "Total energy consumption", "Joules")
    bar(axes[1][1], rows, "networkUsage", "Network usage", "bytes x latency / time")
    bar(axes[1][2], rows, "cloudCost", "Cloud execution cost", "cost units")
    fig.suptitle(f"Smart Parking on iFogSim - placement strategy comparison (topology {topo})",
                 fontsize=13, fontweight="bold")
    fig.tight_layout(rect=(0, 0, 1, 0.95))

    for ext in ("png", "pdf"):
        p = os.path.join(out, f"comparison_{topo}.{ext}")
        fig.savefig(p, dpi=200)
        print("wrote", p)


if __name__ == "__main__":
    main()
