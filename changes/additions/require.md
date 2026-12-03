- **`require(10, condition, "label")` fails a run that rarely draws what it must.** It counts a try
  as `classify` does and asks that at least 10% of tries hold the label. A run fails only when its
  tries make sure the share is lower; while unsure it draws more, up to 16 times as many, and
  passes if still unsure. The failure names each label too rare, its share and what was asked, with
  the `classify` table and a hint on drawing it more often (decision 45).
