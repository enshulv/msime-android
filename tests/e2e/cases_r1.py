from cases import NINE, SHUANGPIN, case
from walk_common import WAIT, every, key, note, shot, t

CASES = [
    case("qp-long", every("womenmingtianyiqiquchifanba", "k"), WAIT, ("cand_button", "expand"), WAIT,
         shot("expanded")),
    case("qp-short", every("xiexieni", "k"), note("short"), key("space"), WAIT, shot("committed"), note("after")),
    case("jp-long", every("wmmtyqqcf", "k"), note("jp"), key("space"), WAIT, shot("committed"), note("after")),
    case("jp-mix", every("womenmtyiqi", "k"), note("mix")),
    case("sp-long", every("womfmktmyiqiquiifjba", "k"), note("sp"), prefs=SHUANGPIN),
    case("sp-short", every("nihc", "k"), note("sp"), prefs=SHUANGPIN),
    case("nine-long", every("966366464842694747824432622", "k"), note("nine"), prefs=NINE),
    case("nine-short", every("64426", "k"), note("nine"), prefs=NINE),
    case("typo", t("nihoa"), WAIT, shot("typo")),
    case("symbols-shi", t("shi"), WAIT, shot("shi")),
]
