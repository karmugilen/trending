// Draws the title, hero-dark.svg and hero-light.svg, with ascii.rest (MIT).
// Run in an empty folder: npm i ascii.rest@0.4.0, copy this file there, then
//   node banner.mjs PATH/TO/docs/images/readme
import { writeFileSync } from "node:fs";
import { bannerSvg } from "ascii.rest/svg";
for (const dark of [true, false])
  writeFileSync(`${process.argv[2]}/hero-${dark ? "dark" : "light"}.svg`, bannerSvg("trending", { color: dark ? ["#ff9f2e", "#35d0e0"] : ["#b35900", "#0b7285"], tagline: "see it rise. before everyone else.", dark }));
