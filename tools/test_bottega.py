"""The board sync's rules, on the same cases as StagesTest.kt. Run: python3 tools/test_bottega.py"""
import os, sys, unittest
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bottega import place, basket, retired, unticked, title, card_key, read, left, leaving, names, standing, mark_built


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
        self.assertEqual(left(text), [("Approdo", "development", "Cielo", "2026-12-10", None),
                                      ("Stemma", "development", None, "2026-12-10", None),
                                      ("Vaglio", "dropped", None, "2026-12-09", None)])
        self.assertEqual(left("## In the basket\n- **Faro**: a lamp\n"), [])

    def test_names(self):
        for t in ("fino-in-fondo", "claude/fino-in-fondo-x1", "Fino in fondo: every list", "Merge pull request #7 from cerniera-studio/fino-in-fondo"):
            self.assertTrue(names(t, "Fino in fondo"), t)
        self.assertTrue(names("basket_albo", "Albo"))
        self.assertFalse(names("Albore: first light", "Albo"))

    def test_standing(self):
        s = lambda **k: standing("Rifornimento", "2026-12-17", "Riserva", k.get("pulls", []), k.get("branches", ["main"]), k.get("commits", []))[0]
        # The host being on main, with work of its own, says nothing about the idea
        self.assertEqual(s(commits=["Kit up to 389596b"], pulls=[(10, "Andatura", "andatura", False, "2026-12-10")]), "waiting")
        self.assertEqual(s(branches=["main", "rifornimento"]), "building")
        self.assertEqual(s(pulls=[(12, "Rifornimento: hours put back", "charge", True, None)], commits=["Rifornimento: first part"]), "building")
        self.assertEqual(s(pulls=[(12, "On the charger", "rifornimento", False, "2026-12-19")]), "built")
        self.assertEqual(s(pulls=[(12, "On the charger", "rifornimento", False, None)]), "waiting")  # closed, not merged
        self.assertEqual(s(commits=["Rifornimento: hours put back"], branches=["main", "rifornimento"]), "built")
        self.assertEqual(s(commits=["Basket: Rifornimento into development in Riserva (Officina)", 'Revert "Rifornimento"']), "waiting")

    def test_leaving(self):
        self.assertEqual(leaving("dropped", None, None, None), ("archive", "Dropped"))
        self.assertEqual(leaving("development", "Cielo", "2026-12-10", None), ("archive", "Built 2026-12-10 in Cielo"))
        self.assertEqual(leaving("development", "Riserva", None, ("waiting", "w")), ("Building", "w"))
        self.assertEqual(leaving("development", "Riserva", None, ("building", "b")), ("Building", "b"))
        self.assertEqual(leaving("development", "Riserva", None, ("built", "m")), ("archive", "m"))
        self.assertEqual(leaving("development", "Indagine", None, None)[0], "Building")
        self.assertEqual(leaving("development", None, None, None), ("Building", "Its own app, not on the board yet"))

    def test_mark_built(self):
        text = "## In the basket\n- **Faro** (added 2026-11-23): a lamp\n\n## Left the basket\n- **Albo** (into development 2026-12-10; in Indagine): the register (FCA)\n- **Vaglio** (dropped 2026-12-09): a sieve\n"
        out = mark_built(text, "albo", "2026-12-11")
        self.assertIn("- **Albo** (into development 2026-12-10; in Indagine; built 2026-12-11): the register (FCA)\n", out)
        self.assertEqual(left(out)[0], ("Albo", "development", "Indagine", "2026-12-10", "2026-12-11"))
        for n in ("Albo",): self.assertIsNone(mark_built(out, n, "2026-12-12"))
        for n in ("Vaglio", "Faro", "Coda"): self.assertIsNone(mark_built(text, n, "2026-12-12"))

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
