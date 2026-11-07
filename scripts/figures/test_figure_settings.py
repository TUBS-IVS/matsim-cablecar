"""The figures that need no run: the registry, the drawing and the CLI of make_figures.py."""

import subprocess
import sys
from pathlib import Path

import pytest

import make_figures
import neon

KEPT = ["architecture", "sharing-rule", "los-scales"]


def test_the_registry_holds_exactly_the_figures_that_need_no_run():
    assert sorted(make_figures.FIGURES) == sorted(KEPT)


@pytest.mark.parametrize("name", KEPT)
def test_a_figure_is_drawn_to_a_png_in_the_out_directory(name, tmp_path):
    neon.setup()
    make_figures.FIGURES[name](tmp_path)
    png = tmp_path / f"{name}.png"
    assert png.read_bytes()[:8] == b"\x89PNG\r\n\x1a\n"
    assert [p.name for p in tmp_path.iterdir()] == [png.name]


def test_only_draws_the_named_figures_and_rejects_unknown_ones(tmp_path):
    script = Path(make_figures.__file__)
    ok = subprocess.run([sys.executable, str(script), "--out", str(tmp_path), "--only", "sharing-rule,los-scales"],
                        capture_output=True, text=True)
    assert ok.returncode == 0, ok.stderr
    assert sorted(p.name for p in tmp_path.iterdir()) == ["los-scales.png", "sharing-rule.png"]
    bad = subprocess.run([sys.executable, str(script), "--out", str(tmp_path), "--only", "queue-day"],
                         capture_output=True, text=True)
    assert bad.returncode != 0 and "unknown figure queue-day" in bad.stderr
