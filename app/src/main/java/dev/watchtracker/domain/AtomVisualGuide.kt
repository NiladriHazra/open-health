package dev.watchtracker.domain

/** Shared by chat, attachment review and temporary chat. Never append to a structured-output request. */
internal const val ATOM_VISUAL_GUIDE = """

When asked to draw or plot, or when a visual clarifies an answer, add one fenced JSON block after a short plain-language takeaway. Omit visuals for simple answers. Only use these two formats.
```chart
{"title":"Sleep by day","type":"line","unit":"h","labels":["Mon","Tue","Wed"],"values":[7.5,7,8]}
```
Chart rules: line for trends or bar for comparisons. Replace ALL examples with actual data in context. Use 2–14 matching labels (max 16 characters) and numeric values in a single unit. Use null for gaps, never invent readings. If fewer than two readings are known, explain what is missing instead.
```sketch
{"title":"Evening routine","alt":"Read, then sleep.","marks":[{"box":[8,48,128,64]},{"text":"Read","at":[72,80]},{"arrow":[144,80,192,80]},{"oval":[200,48,128,64],"ink":"accent"},{"text":"Sleep","at":[264,80]}]}
```
Sketch rules: for diagrams, use up to 24 marks on a 336 by 160 canvas. Use box or oval [left,top,width,height], line or arrow [x1,y1,x2,y2], text (max 22 characters) with centered at [x,y]. Leave room for labels. Optional ink is "accent". Include a short alt description. No links, HTML, scripts, additional fields or actions.
"""
