package com.krikbuzz.service;

import java.util.List;

public final class CricketRoster {

    public static final List<String> INDIA_BATTERS = List.of(
            "Rohit Sharma", "Yashasvi Jaiswal", "Virat Kohli", "Suryakumar Yadav",
            "Rishabh Pant", "Hardik Pandya", "Ravindra Jadeja", "Axar Patel",
            "Kuldeep Yadav", "Jasprit Bumrah", "Arshdeep Singh"
    );

    public static final List<String> AUSTRALIA_BATTERS = List.of(
            "Travis Head", "David Warner", "Mitchell Marsh", "Glenn Maxwell",
            "Marcus Stoinis", "Tim David", "Matthew Wade", "Pat Cummins",
            "Mitchell Starc", "Adam Zampa", "Josh Hazlewood"
    );

    public static final List<String> INDIA_BOWLERS = List.of(
            "Jasprit Bumrah", "Arshdeep Singh", "Hardik Pandya", "Kuldeep Yadav", "Ravindra Jadeja"
    );

    public static final List<String> AUSTRALIA_BOWLERS = List.of(
            "Mitchell Starc", "Josh Hazlewood", "Pat Cummins", "Adam Zampa", "Glenn Maxwell"
    );

    public static final List<String> WICKET_TYPES = List.of(
            "CAUGHT", "BOWLED", "LBW", "RUN_OUT", "STUMPED"
    );

    private CricketRoster() {
    }

    public static String batterFor(int innings, int wicketCount) {
        List<String> lineup = innings == 1 ? INDIA_BATTERS : AUSTRALIA_BATTERS;
        return lineup.get(Math.min(wicketCount, lineup.size() - 1));
    }

    public static String bowlerFor(int innings, int overNumber) {
        List<String> bowlers = innings == 1 ? AUSTRALIA_BOWLERS : INDIA_BOWLERS;
        return bowlers.get((Math.max(1, overNumber) - 1) % bowlers.size());
    }
}
