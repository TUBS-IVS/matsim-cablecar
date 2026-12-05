"""Render the queueing guide's equations as PNGs for GitHub's mobile Markdown view."""

from pathlib import Path

import neon


OUTPUT = Path(__file__).resolve().parents[2] / "docs" / "img"


def equation_card(name, title, rows):
    """Lay out one equation per row, with an optional condition on the right."""
    width = 4.6
    row_height = 0.62
    height = 0.57 + row_height * len(rows)
    fig = neon.card(width, height)
    fig.text(0.06, 1 - 0.17 / height, title, va="top", fontsize=13, color=neon.CYAN)
    for i, (formula, condition) in enumerate(rows):
        y = 1 - (0.50 + row_height * (i + 0.5)) / height
        fig.text(0.06, y, "$" + formula + "$", va="center", fontsize=17, color=neon.TEXT)
        if condition:
            fig.text(0.94, y, "$" + condition + "$", va="center", ha="right",
                     fontsize=13, color=neon.TEXT2)
    neon.save(fig, OUTPUT / f"queueing-{name}.png", glow=False)


if __name__ == "__main__":
    neon.setup()
    equation_card("wait", "Waiting time and queue length", [
        (r"w_i=s_i-a_i", ""),
        (r"W(t)=\sum_i \mathbf{1}\{a_i\leq t<s_i\}", ""),
    ])
    equation_card("step", "Occupancy limit under the step rule", [
        (r"L(q)=g", r"q\leq q_a"),
        (r"L(q)=g+\left\lfloor (C-g)\frac{q-q_a}{q_f-q_a}\right\rfloor", r"q_a<q<q_f"),
        (r"L(q)=C", r"q\geq q_f"),
    ])
    equation_card("sharing", "Probability of accepting the next place", [
        (r"F(Q)=\beta\,\frac{Q}{C}", ""),
        (r"z=\alpha+F(Q)-\gamma\,\frac{n}{C-1}", ""),
        (r"P(n,Q)=\frac{1}{1+\exp(-z)}", r"1\leq n<C"),
    ])
    equation_card("target", "Queue needed for the last place", [
        (r"\ell=\ln\!\left(\frac{p}{1-p}\right)", r"0<p<1"),
        (r"Q_{\min}=\max\!\left(0,\left\lceil\frac{C}{\beta}(\ell-\alpha+\gamma)\right\rceil\right)", r"\beta>0"),
    ])
    equation_card("occupancy", "Passenger count at departure", [
        (r"\Pr(N\geq k)=p_k", r"1\leq k\leq K"),
        (r"\Pr(N=k)=p_k-p_{k+1}", r"1\leq k\leq K"),
        (r"\mathrm{E}[N]=\sum_{k=1}^{K}p_k", ""),
    ])
