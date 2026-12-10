"""The board sync's rules, on the same cases as StagesTest.kt. Run: python3 tools/test_bottega.py"""
import os, sys, unittest
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bottega import place, basket, retired, unticked, title, card_key, read, left, leaving


class Rules(unittest.TestCase):
    def test_branch_build_is_building(self):
        self.assertEqual(place("claude-md", 46, 45, [], 0), ("Building", "Build 46 on branch claude-md, not on main"))

    def test_no_main_build_is_building(self):
        self.assertEqual(place(None, 3, None, [], None)[0], "Building")

    def test_open_pull_is_building(self):
        self.assertEqual(place(None, 75, 75, ["#8 tape"], 0), ("Building", "Open: #8 tape"))

    def test_checks_left_is_polish(self):
        self.assertEqual(place(None, 38, 38, [], 13), ("Polish", "Build 38 on main · 13 still to see on the Fold"))

    def test_nothing_left_is_shipped(self):
        self.assertEqual(place(None, 153, 153, [], 0)[0], "Shipped")
        self.assertEqual(place(None, 153, 153, [], None)[1], "Build 153 on main")

    def test_basket_lines(self):
        text = "# Holding basket\n\n- **Not this**: above the heading\n\n## In the basket\n\n- **Faro**: a lamp\n- **Stemma** icons\n* **Vaglio** — a sieve\n\n## Left\n- **Coda**: gone\n"
        self.assertEqual(basket(text), [("Faro", "a lamp"), ("Stemma", "icons"), ("Vaglio", "a sieve")])

    def test_basket_dates_are_not_the_line(self):
        text = "## In the basket\n- **Faro** (added 2026-11-23): a lamp\n- **Albo** (added 2026-12-04; reviewed 2026-12-09): the register\n"
        self.assertEqual(basket(text), [("Faro", "a lamp"), ("Albo", "the register")])

    def test_left_is_not_in_the_basket(self):
        text = "## In the basket\n- **Faro** (added 2026-11-23): a lamp\n\n## Left the basket\n- **Vaglio** (dropped 2026-12-09): a sieve\n"
        self.assertEqual(basket(text), [("Faro", "a lamp")])

    def test_left_lines(self):
        text = ("## In the basket\n- **Faro**: a lamp\n\n## Left the basket\n\nHow each idea left.\n\n"
                "- **Approdo** (into development 2026-12-10; in Cielo): the weather there\n"
                "- **Stemma** (into development 2026-12-10; own app): icons\n"
                "- **Vaglio** (dropped 2026-12-09): a sieve\n- **Odd**: no bracket, ignored\n")
        self.assertEqual(left(text), [("Approdo", "development", "Cielo", "2026-12-10"),
                                      ("Stemma", "development", None, "2026-12-10"),
                                      ("Vaglio", "dropped", None, "2026-12-09")])
        self.assertEqual(left("## In the basket\n- **Faro**: a lamp\n"), [])

    def test_leaving(self):
        want = {"Cielo": ("Shipped", "Build 60 on main"), "Sveglia": ("Building", "Open: #9 diurno"), "Riserva": ("Polish", "…")}
        self.assertEqual(leaving("Vaglio", "dropped", None, want), ("archive", "Dropped"))
        self.assertEqual(leaving("Approdo", "development", "Cielo", want), ("archive", "In Cielo, now on main"))
        self.assertEqual(leaving("Andatura", "development", "riserva", want)[0], "archive")
        self.assertEqual(leaving("Diurno", "development", "Sveglia", want), ("Building", "Being built in Sveglia"))
        self.assertEqual(leaving("Nuovo", "development", "Nowhere", want)[0], "Building")
        self.assertEqual(leaving("Lume", "development", "fold-widgets", {"Fold Widgets": ("Shipped", "")})[0], "archive")
        self.assertEqual(leaving("Stemma", "development", None, want), ("Building", "Its own app, not on the board yet"))

    def test_repo_basket_reads(self):
        root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
        self.assertGreater(len(basket(read(os.path.join(root, "BASKET.md")))), 0)

    def test_retired_comes_from_officina(self):
        self.assertIn("trafila", retired())

    def test_unticked_and_title(self):
        self.assertEqual(unticked("## A\n- [ ] one\n- [x] two\n  - [ ] three\n"), 2)
        self.assertEqual(title("fold-widgets"), "Fold Widgets")


    def test_card_key(self):
        self.assertEqual(card_key("Faro: a lamp between two phones"), "faro")
        self.assertEqual(card_key("Fold Widgets"), "fold widgets")
        self.assertEqual(card_key("Fold-motion — closing"), "fold-motion")
        self.assertEqual(card_key("Stemma"), "stemma")


if __name__ == "__main__":
    unittest.main()
