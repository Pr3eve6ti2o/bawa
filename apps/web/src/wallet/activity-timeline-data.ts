// GENERATED — do not hand-edit. Regenerate with: node scripts/generate-activity-timeline.mjs
// Source: git history at 97d2887c48c6644a0d173b523478379629d9d506 (through 2026-12-26). Days are calendar days (author date);
// merges count as commits but carry no file/line counts (git reports no diff for them).
export type ActivityTimelineLabel = { label: string; commits: number };
export type ActivityTimelineDay = {
  date: string;
  commits: number;
  filesChanged: number;
  insertions: number;
  deletions: number;
  labels: ActivityTimelineLabel[];
};
export type ActivityTimeline = { generatedFrom: string; generatedAt: string; days: ActivityTimelineDay[] };
export const ACTIVITY_TIMELINE: ActivityTimeline = {
  "generatedFrom": "97d2887c48c6644a0d173b523478379629d9d506",
  "generatedAt": "2026-12-26",
  "days": [
    {
      "date": "2026-10-05",
      "commits": 9,
      "filesChanged": 37,
      "insertions": 10638,
      "deletions": 5587,
      "labels": [
        {
          "label": "Documentation",
          "commits": 6
        },
        {
          "label": "Wallet",
          "commits": 2
        },
        {
          "label": "Security",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-10-30",
      "commits": 2,
      "filesChanged": 16,
      "insertions": 3048,
      "deletions": 85,
      "labels": [
        {
          "label": "Documentation",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-11-01",
      "commits": 1,
      "filesChanged": 21,
      "insertions": 9110,
      "deletions": 58,
      "labels": [
        {
          "label": "Documentation",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-08",
      "commits": 1,
      "filesChanged": 6,
      "insertions": 325,
      "deletions": 11,
      "labels": [
        {
          "label": "Security",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-09",
      "commits": 4,
      "filesChanged": 45,
      "insertions": 15016,
      "deletions": 10723,
      "labels": [
        {
          "label": "Documentation",
          "commits": 2
        },
        {
          "label": "Android app",
          "commits": 1
        },
        {
          "label": "add AI entry and routing layer (Phase 2)",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-10",
      "commits": 36,
      "filesChanged": 222,
      "insertions": 32056,
      "deletions": 1131,
      "labels": [
        {
          "label": "Documentation",
          "commits": 10
        },
        {
          "label": "Android app",
          "commits": 2
        },
        {
          "label": "Security",
          "commits": 2
        },
        {
          "label": "Wallet",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-11-11",
      "commits": 1,
      "filesChanged": 212,
      "insertions": 26639,
      "deletions": 161,
      "labels": [
        {
          "label": "Wallet",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-12",
      "commits": 51,
      "filesChanged": 168,
      "insertions": 25466,
      "deletions": 1316,
      "labels": [
        {
          "label": "Documentation",
          "commits": 19
        },
        {
          "label": "Watch-only wallets",
          "commits": 4
        },
        {
          "label": "Security",
          "commits": 3
        },
        {
          "label": "Android app",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-11-13",
      "commits": 22,
      "filesChanged": 176,
      "insertions": 27743,
      "deletions": 1277,
      "labels": [
        {
          "label": "Documentation",
          "commits": 12
        },
        {
          "label": "Wallet",
          "commits": 4
        },
        {
          "label": "Tests",
          "commits": 2
        },
        {
          "label": "Security",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-14",
      "commits": 8,
      "filesChanged": 44,
      "insertions": 8353,
      "deletions": 3017,
      "labels": [
        {
          "label": "Documentation",
          "commits": 6
        },
        {
          "label": "Tests",
          "commits": 1
        },
        {
          "label": "Wallet",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-15",
      "commits": 1,
      "filesChanged": 3,
      "insertions": 10,
      "deletions": 4,
      "labels": [
        {
          "label": "Fix prebuild wasm refresh: copy as explicit…",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-17",
      "commits": 528,
      "filesChanged": 82,
      "insertions": 13456,
      "deletions": 1730,
      "labels": [
        {
          "label": "Documentation",
          "commits": 100
        },
        {
          "label": "Security",
          "commits": 39
        },
        {
          "label": "Tests",
          "commits": 23
        },
        {
          "label": "Android app",
          "commits": 19
        }
      ]
    },
    {
      "date": "2026-11-18",
      "commits": 94,
      "filesChanged": 213,
      "insertions": 16438,
      "deletions": 1219,
      "labels": [
        {
          "label": "Security",
          "commits": 10
        },
        {
          "label": "Merge",
          "commits": 8
        },
        {
          "label": "Documentation",
          "commits": 5
        },
        {
          "label": "Tests",
          "commits": 5
        }
      ]
    },
    {
      "date": "2026-11-19",
      "commits": 73,
      "filesChanged": 706,
      "insertions": 47482,
      "deletions": 30212,
      "labels": [
        {
          "label": "Documentation",
          "commits": 21
        },
        {
          "label": "Security",
          "commits": 8
        },
        {
          "label": "Interface polish",
          "commits": 6
        },
        {
          "label": "Token verification",
          "commits": 4
        }
      ]
    },
    {
      "date": "2026-11-20",
      "commits": 105,
      "filesChanged": 367,
      "insertions": 27364,
      "deletions": 6164,
      "labels": [
        {
          "label": "Tests",
          "commits": 14
        },
        {
          "label": "Documentation",
          "commits": 12
        },
        {
          "label": "Security",
          "commits": 10
        },
        {
          "label": "Prices",
          "commits": 7
        }
      ]
    },
    {
      "date": "2026-11-21",
      "commits": 24,
      "filesChanged": 67,
      "insertions": 5228,
      "deletions": 542,
      "labels": [
        {
          "label": "Documentation",
          "commits": 5
        },
        {
          "label": "Interface polish",
          "commits": 2
        },
        {
          "label": "Merge",
          "commits": 2
        },
        {
          "label": "Send",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-11-22",
      "commits": 11,
      "filesChanged": 134,
      "insertions": 16271,
      "deletions": 1255,
      "labels": [
        {
          "label": "Interface polish",
          "commits": 4
        },
        {
          "label": "Token verification",
          "commits": 2
        },
        {
          "label": "Captcha guides",
          "commits": 1
        },
        {
          "label": "Chain support",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-23",
      "commits": 158,
      "filesChanged": 313,
      "insertions": 54408,
      "deletions": 14816,
      "labels": [
        {
          "label": "Documentation",
          "commits": 60
        },
        {
          "label": "Token verification",
          "commits": 13
        },
        {
          "label": "Prices",
          "commits": 9
        },
        {
          "label": "QR cards",
          "commits": 8
        }
      ]
    },
    {
      "date": "2026-11-24",
      "commits": 45,
      "filesChanged": 306,
      "insertions": 26146,
      "deletions": 2979,
      "labels": [
        {
          "label": "Token verification",
          "commits": 19
        },
        {
          "label": "Captcha guides",
          "commits": 4
        },
        {
          "label": "Documentation",
          "commits": 4
        },
        {
          "label": "QR cards",
          "commits": 4
        }
      ]
    },
    {
      "date": "2026-11-25",
      "commits": 53,
      "filesChanged": 187,
      "insertions": 24231,
      "deletions": 2276,
      "labels": [
        {
          "label": "Documentation",
          "commits": 10
        },
        {
          "label": "Security",
          "commits": 7
        },
        {
          "label": "QR cards",
          "commits": 5
        },
        {
          "label": "Interface polish",
          "commits": 3
        }
      ]
    },
    {
      "date": "2026-11-26",
      "commits": 18,
      "filesChanged": 68,
      "insertions": 14553,
      "deletions": 4591,
      "labels": [
        {
          "label": "Security",
          "commits": 3
        },
        {
          "label": "Documentation",
          "commits": 2
        },
        {
          "label": "WalletConnect",
          "commits": 2
        },
        {
          "label": "Android app",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-11-27",
      "commits": 56,
      "filesChanged": 251,
      "insertions": 16914,
      "deletions": 7283,
      "labels": [
        {
          "label": "Interface polish",
          "commits": 7
        },
        {
          "label": "Security",
          "commits": 7
        },
        {
          "label": "Send",
          "commits": 6
        },
        {
          "label": "Android app",
          "commits": 4
        }
      ]
    },
    {
      "date": "2026-11-28",
      "commits": 161,
      "filesChanged": 434,
      "insertions": 35801,
      "deletions": 5386,
      "labels": [
        {
          "label": "Documentation",
          "commits": 47
        },
        {
          "label": "QR cards",
          "commits": 21
        },
        {
          "label": "Token verification",
          "commits": 19
        },
        {
          "label": "Send",
          "commits": 14
        }
      ]
    },
    {
      "date": "2026-11-29",
      "commits": 93,
      "filesChanged": 336,
      "insertions": 24018,
      "deletions": 4207,
      "labels": [
        {
          "label": "Documentation",
          "commits": 17
        },
        {
          "label": "Android app",
          "commits": 9
        },
        {
          "label": "Send",
          "commits": 9
        },
        {
          "label": "Security",
          "commits": 7
        }
      ]
    },
    {
      "date": "2026-11-30",
      "commits": 60,
      "filesChanged": 179,
      "insertions": 14568,
      "deletions": 1675,
      "labels": [
        {
          "label": "Documentation",
          "commits": 11
        },
        {
          "label": "Token verification",
          "commits": 7
        },
        {
          "label": "History",
          "commits": 5
        },
        {
          "label": "Send",
          "commits": 3
        }
      ]
    },
    {
      "date": "2026-12-01",
      "commits": 124,
      "filesChanged": 569,
      "insertions": 24820,
      "deletions": 5271,
      "labels": [
        {
          "label": "Documentation",
          "commits": 30
        },
        {
          "label": "Audit fixes",
          "commits": 17
        },
        {
          "label": "Android app",
          "commits": 10
        },
        {
          "label": "Tests",
          "commits": 6
        }
      ]
    },
    {
      "date": "2026-12-02",
      "commits": 262,
      "filesChanged": 621,
      "insertions": 27673,
      "deletions": 5895,
      "labels": [
        {
          "label": "Documentation",
          "commits": 20
        },
        {
          "label": "Tests",
          "commits": 17
        },
        {
          "label": "Android app",
          "commits": 14
        },
        {
          "label": "Interface polish",
          "commits": 10
        }
      ]
    },
    {
      "date": "2026-12-03",
      "commits": 60,
      "filesChanged": 136,
      "insertions": 8894,
      "deletions": 1572,
      "labels": [
        {
          "label": "Interface polish",
          "commits": 6
        },
        {
          "label": "Android app",
          "commits": 5
        },
        {
          "label": "Tests",
          "commits": 4
        },
        {
          "label": "Token verification",
          "commits": 4
        }
      ]
    },
    {
      "date": "2026-12-04",
      "commits": 43,
      "filesChanged": 137,
      "insertions": 11042,
      "deletions": 1190,
      "labels": [
        {
          "label": "Documentation",
          "commits": 10
        },
        {
          "label": "History",
          "commits": 4
        },
        {
          "label": "Send",
          "commits": 4
        },
        {
          "label": "Chain support",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-05",
      "commits": 40,
      "filesChanged": 151,
      "insertions": 6517,
      "deletions": 1624,
      "labels": [
        {
          "label": "Documentation",
          "commits": 7
        },
        {
          "label": "Chain support",
          "commits": 4
        },
        {
          "label": "Watch-only wallets",
          "commits": 4
        },
        {
          "label": "Security",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-06",
      "commits": 78,
      "filesChanged": 276,
      "insertions": 37852,
      "deletions": 22470,
      "labels": [
        {
          "label": "Documentation",
          "commits": 27
        },
        {
          "label": "Merge",
          "commits": 10
        },
        {
          "label": "Security",
          "commits": 7
        },
        {
          "label": "Token verification",
          "commits": 6
        }
      ]
    },
    {
      "date": "2026-12-07",
      "commits": 28,
      "filesChanged": 129,
      "insertions": 9200,
      "deletions": 7361,
      "labels": [
        {
          "label": "Documentation",
          "commits": 12
        },
        {
          "label": "Interface polish",
          "commits": 6
        },
        {
          "label": "Android app",
          "commits": 4
        },
        {
          "label": "Add template screenshots: galleries (20 files)",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-12-08",
      "commits": 29,
      "filesChanged": 132,
      "insertions": 8732,
      "deletions": 1747,
      "labels": [
        {
          "label": "Documentation",
          "commits": 15
        },
        {
          "label": "Tests",
          "commits": 3
        },
        {
          "label": "Chain support",
          "commits": 2
        },
        {
          "label": "History",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-09",
      "commits": 17,
      "filesChanged": 92,
      "insertions": 3492,
      "deletions": 637,
      "labels": [
        {
          "label": "Prices",
          "commits": 5
        },
        {
          "label": "Chain support",
          "commits": 1
        },
        {
          "label": "D7/H1/429 fixes",
          "commits": 1
        },
        {
          "label": "Documentation",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-12-10",
      "commits": 53,
      "filesChanged": 143,
      "insertions": 4165,
      "deletions": 954,
      "labels": [
        {
          "label": "Documentation",
          "commits": 6
        },
        {
          "label": "Interface polish",
          "commits": 4
        },
        {
          "label": "History",
          "commits": 3
        },
        {
          "label": "Chain support",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-11",
      "commits": 66,
      "filesChanged": 201,
      "insertions": 14104,
      "deletions": 6107,
      "labels": [
        {
          "label": "Documentation",
          "commits": 18
        },
        {
          "label": "Prices",
          "commits": 12
        },
        {
          "label": "Interface polish",
          "commits": 6
        },
        {
          "label": "Tests",
          "commits": 3
        }
      ]
    },
    {
      "date": "2026-12-12",
      "commits": 82,
      "filesChanged": 334,
      "insertions": 12948,
      "deletions": 6547,
      "labels": [
        {
          "label": "Interface polish",
          "commits": 14
        },
        {
          "label": "Documentation",
          "commits": 13
        },
        {
          "label": "Tests",
          "commits": 4
        },
        {
          "label": "History",
          "commits": 3
        }
      ]
    },
    {
      "date": "2026-12-13",
      "commits": 29,
      "filesChanged": 171,
      "insertions": 9426,
      "deletions": 2315,
      "labels": [
        {
          "label": "Documentation",
          "commits": 8
        },
        {
          "label": "History",
          "commits": 2
        },
        {
          "label": "Send",
          "commits": 2
        },
        {
          "label": "Swap",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-14",
      "commits": 49,
      "filesChanged": 295,
      "insertions": 10604,
      "deletions": 28771,
      "labels": [
        {
          "label": "Documentation",
          "commits": 8
        },
        {
          "label": "QR cards",
          "commits": 5
        },
        {
          "label": "Interface polish",
          "commits": 4
        },
        {
          "label": "Android app",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-15",
      "commits": 52,
      "filesChanged": 99,
      "insertions": 2984,
      "deletions": 596,
      "labels": [
        {
          "label": "Swap",
          "commits": 3
        },
        {
          "label": "Token verification",
          "commits": 3
        },
        {
          "label": "Chain support",
          "commits": 2
        },
        {
          "label": "History",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-16",
      "commits": 75,
      "filesChanged": 333,
      "insertions": 10557,
      "deletions": 2249,
      "labels": [
        {
          "label": "Swap",
          "commits": 5
        },
        {
          "label": "Security",
          "commits": 4
        },
        {
          "label": "Wallet",
          "commits": 4
        },
        {
          "label": "Documentation",
          "commits": 3
        }
      ]
    },
    {
      "date": "2026-12-17",
      "commits": 60,
      "filesChanged": 241,
      "insertions": 11096,
      "deletions": 1778,
      "labels": [
        {
          "label": "Android app",
          "commits": 5
        },
        {
          "label": "Documentation",
          "commits": 5
        },
        {
          "label": "Iteration 54 registry stamp",
          "commits": 2
        },
        {
          "label": "Token verification",
          "commits": 2
        }
      ]
    },
    {
      "date": "2026-12-23",
      "commits": 26,
      "filesChanged": 145,
      "insertions": 4528,
      "deletions": 3492,
      "labels": [
        {
          "label": "Documentation",
          "commits": 14
        },
        {
          "label": "Swap",
          "commits": 2
        },
        {
          "label": "Android app",
          "commits": 1
        },
        {
          "label": "Captcha guides",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-12-24",
      "commits": 65,
      "filesChanged": 1754,
      "insertions": 350296,
      "deletions": 28925,
      "labels": [
        {
          "label": "Android app",
          "commits": 15
        },
        {
          "label": "Documentation",
          "commits": 10
        },
        {
          "label": "Swap",
          "commits": 4
        },
        {
          "label": "Tests",
          "commits": 3
        }
      ]
    },
    {
      "date": "2026-12-25",
      "commits": 16,
      "filesChanged": 99,
      "insertions": 2812,
      "deletions": 573,
      "labels": [
        {
          "label": "Android app",
          "commits": 6
        },
        {
          "label": "remote-tracking branch…",
          "commits": 2
        },
        {
          "label": "Documentation",
          "commits": 1
        },
        {
          "label": "Security",
          "commits": 1
        }
      ]
    },
    {
      "date": "2026-12-26",
      "commits": 10,
      "filesChanged": 175,
      "insertions": 6254,
      "deletions": 454,
      "labels": [
        {
          "label": "Security",
          "commits": 2
        },
        {
          "label": "Chain support",
          "commits": 1
        },
        {
          "label": "Documentation",
          "commits": 1
        },
        {
          "label": "Fix audit should-do lane 6: endpoints,…",
          "commits": 1
        }
      ]
    }
  ]
};
