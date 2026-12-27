---
title: Privacy
description: What this site records when you read it, and how to turn that off.
---

What does this site record about you? Very little, and nothing that says who you are. We use it to
see which pages get read and where they lose people, not to know who's reading.

## No cookies, nothing that follows you

This site sets no cookies. It has no ads, no tracking pixels and nothing that follows you from one
site to another.

## What's counted

The site counts its visits with [Umami](https://umami.is), analytics without cookies, on our own
Umami instance, not a third-party analytics or ad service. For each page you open, it counts:

- the page, and the page you came from, if your browser says;
- your browser, operating system and kind of device, your screen size and your language;
- roughly where you are: the country, sometimes the region or city, worked out from your IP
  address.

Umami uses your IP address to work out where a visit comes from and to tell one visit from
another, and doesn't keep it. It knows no name, email or account, and what it keeps can't link a
visit here to you or to anything you do elsewhere.

Downloading the cheatsheet's PDF counts as an event, with the paper you picked, A4 or US Letter,
and the edition, such as Java or Rust.

## Replays and heatmaps

A sample of visits, currently about 15%, is also recorded as a replay: what the page showed, and
how the visitor moved, scrolled and clicked through it. A replay is a recording of one anonymous
visit, and anything typed into a box, the search included, is masked in your browser before it's
sent: the replay shows that something was typed, not what.

From a sample of visits too, clicks and how far down a page people scroll go into heatmaps, which
show where a page is clicked across many visits, not what any one visitor did.

## What isn't kept

The counts are totals. Since nothing kept can identify you, there's nothing about you to look up
or delete.

Your browser keeps a few choices for this site, each only once you make it: light or dark theme;
the edition you read the pages in, such as Java or Rust; and the tab you last picked where a page
offers a choice, such as Gradle or Maven, or your operating system. They stay in your browser and
are never sent.

## Turning it off

Umami stops counting your visits to this site once your browser has this set. Open your browser's
developer console on any page here and enter:

```js
localStorage.setItem('umami.disabled', 1);
```

It holds for this site, in this browser, until you clear the site's data or enter
`localStorage.removeItem('umami.disabled')`. The page still loads Umami's scripts, but they send
nothing about your visit: no page views, no replay, no clicks. A content blocker that blocks
Umami works too.

So does Do Not Track: if your browser sends it, Umami counts nothing on this site, and with no
visit counted, nothing is recorded for a replay or a heatmap either.

## Who sees it

What Umami records is for this project, to make the docs better. It isn't sold, and it isn't
shared. The pages themselves are served by Cloudflare Pages.

Questions about any of this are welcome in
[proptastic's GitHub issues](https://github.com/proptastic/proptastic/issues).
