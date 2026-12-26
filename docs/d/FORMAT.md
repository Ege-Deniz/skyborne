# What comes after the #

`d/` shows one dragon. Which one is written in the address, after the `#`:

    https://ege-deniz.github.io/underwing/d/#1&d=rimeback&c=aurora&k=3ab3da&n=Biscuit&t=shy&m=met_hand.1,caught_unasked.12,too_big.41

A browser never sends the part after the `#` to a server, so nobody but the person who opens it sees it. The game puts the address on the clipboard and contacts nobody.

## The parts

The first part is the version, `1`. After that come pairs, `letter=value`, with `&` between them. Any order, and only `d` has to be there.

| | What it is | Written as | If it's missing or odd |
|---|---|---|---|
| `d` | the kind of dragon | `nightglide` `cinderhorn` `tidewyrm` `rimeback` `twinstorm` `thornquill` `duneskate` `mirehood` `lumenmoth` | the page says it can't draw that one yet, and shows one of the nine |
| `c` | its coat, the one you see | the coat's id in `Coat.java`, such as `aurora`. Left out for the classic coat | the classic coat |
| `s` | its markings, the ones you see | one or two `marking.shade`, with a comma between. `socks` `blaze` `stripes` `patches` `spots` `cape` `bands` `speckles` `lace`, and `pale` `dark` `copper` `bright`. Left out for a plain one | that marking is left out |
| `k` | the colour of the saddle cloth | six hex digits, no `#`. Left out when it has no saddle | no saddle |
| `n` | its name | UTF-8, percent-encoded, a space is `%20`. 24 letters at most | "A Rimeback" |
| `t` | its temper | `brave` `shy` `playful` `lazy` `greedy` | the line is left out, and it just stands there |
| `g` | how far it has grown | `0` to `99`, only while it's small | grown |
| `m` | what it remembers | up to three `key.day`, with commas between. The key is the one in `story.skyborne.<key>`, the day is the one in the book, so the first day is `1` | that line is left out |

Without `m` there is no diary. Without anything after the `#`, the page says in one line what it's for.

## Rules

1. **Never write a place, a player, a world or a position into it.** Memories keep details, such as where it was. They stay in the game. The words on the page come from `site/words.json`, where those parts of the sentence have been taken out.
2. **Old addresses keep working.** Don't rename a coat, a kind or a memory without leaving the old name in `words.json` as well. A coat, a temper, a memory or a letter the page doesn't know is skipped, and the rest still shows.
3. **New letters are fine** and need no new version: older pages skip them. Raise the version only if a letter that's here already changes its meaning. The page reads any version, and takes from it what it knows.
4. **Everything in it comes from a stranger.** `read.js` only lets through what is on a list, and the name, which is cleaned and cut to 24 letters. `d.js` puts all of it on the page with `textContent`. Keep it that way.

What cleaning a name means, on both sides: normalised to NFC, the `§` colour codes taken out, all kinds of space made into one plain space, everything invisible or right-to-left-overriding taken out (`\p{C}`), then cut to 24 code points. The page also allows no more than two accents on top of each other.

The page forgives a few things chats do to addresses: `&amp;` for `&`, a full stop or bracket stuck to the end, `+` for a space, a broken `%`, and a whole address that has been percent-encoded once more. It reads the first 900 characters.

## How the game builds it

`src/main/java/dev/skyborne/client/SendDragon.java` does this:

1. Start with `https://ege-deniz.github.io/underwing/d/#1&d=` and `dragon.getSpecies().id`.
2. `c`: `Coat.textureSuffix(species, Coat.visible(genes))` without its first `_`. Skip it when that's empty. Never send the hidden coat.
3. `s`: `Coat.markingsId(genes)`. Skip it when that's empty.
4. `k`: only when `hasDragonSaddle()`. `getCloth()` as `%06x`.
5. `n`: only when `getCustomName()` isn't null. Clean it, then `URLEncoder.encode(name, UTF_8)` with `+` changed to `%20`.
6. `t`: `getPersonality().id`. Always there, and always after the name, so the address never ends in something a chat would cut off.
7. `g`: only when `isBaby()`. `getGrowth()` times 100, rounded down, from 0 to 99.
8. `m`: up to three memories, each key once.
   - First, in this order, any of these it has: `caught_unasked`, `met_snare`, `starlit`, `too_big`, `came_back`.
   - Then the latest others, newest first.
   - Never `struck` (nobody else's business), nor `favorite`, `skill` and `egg` (they mean nothing without their details).
   - Then put the three in the order they happened, and write `key` + `.` + (`day` + 1).

That comes to 100 to 200 characters. The longest it can get, with 24 emoji for a name, is about 460.

It does not send the garland, the falling star, the parents, what it loves, or how it feels about you.

## Three to try

    #1&d=thornquill&c=blossom&k=c24a3e&n=Sir%20Prickles&t=greedy&m=hatched.3,on_head.5,too_big.41
    #1&d=lumenmoth&n=Pudding&t=lazy&g=20&m=hatched.3,fetch.6
    #1&d=skywhale&n=Moss

The last one is a kind that doesn't exist.

## The words

`site/words.json` is written by `python3 tools/studio/gen_web.py` out of `en_us.json`, so the diary is always in the game's own words. Run it again after changing a `story.skyborne.*`, `species.skyborne.*` or `coat.skyborne.*` line.
