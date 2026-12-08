# Third-party notices

Some of the agent skills in `.claude/skills/` come from open-source projects. The adapted ones were trimmed
and changed for IronVault and name their source on their first lines; the ones marked "unchanged" are copied
as published, with their own license field or file.

| Skill | Source | License |
|---|---|---|
| `api-design` | https://github.com/sivaprasadreddy/sivalabs-agent-skills | MIT |
| `jpa-patterns` | https://github.com/piomin/claude-ai-spring-boot | Apache License 2.0 |
| `testing-patterns` | https://github.com/piomin/claude-ai-spring-boot | Apache License 2.0 |
| `receiving-code-review` | https://github.com/obra/superpowers, Copyright (c) 2025 Jesse Vincent | MIT |
| `verification-before-completion` | https://github.com/obra/superpowers, Copyright (c) 2025 Jesse Vincent | MIT |
| `test-driven-development` | https://github.com/obra/superpowers, Copyright (c) 2025 Jesse Vincent | MIT |
| `systematic-debugging` | https://github.com/obra/superpowers, Copyright (c) 2025 Jesse Vincent | MIT |
| `angular-developer` | https://github.com/angular/skills (commit d934700), Copyright 2026 Google LLC, unchanged | MIT |
| `angular-new-app` | https://github.com/angular/skills (commit d934700), Angular Team @ Google, unchanged | MIT |
| `frontend-design` | https://github.com/anthropics/skills (commit 41bbe19), unchanged, license text in its folder | Apache License 2.0 |

## Web app

| Item | Source | License |
|---|---|---|
| `frontend/public/landing/hero.mp4` and `hero.jpg` (landing page video and its poster), "Women talking while looking at the laptop" by Kampus Production | https://www.pexels.com/video/women-talking-while-looking-at-the-laptop-8631874/ | Pexels License (free to use, no attribution required) |
| `qrcode` (npm package that draws the QR code) | https://github.com/soldair/node-qrcode | MIT |

## MIT License

The copyright notices are the ones of each source repository above.

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without
limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the
Software, and to permit persons to whom the Software is furnished to do so, subject to the following
conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions
of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED
TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF
CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.

## Apache License 2.0

`jpa-patterns`, `testing-patterns` and `frontend-design` are licensed under the Apache License, Version 2.0
(the full text is in `.claude/skills/frontend-design/LICENSE.txt`). You may obtain a
copy of the License at https://www.apache.org/licenses/LICENSE-2.0. Distributed on an "AS IS" basis, without
warranties or conditions of any kind. Changes made for IronVault to `jpa-patterns` and `testing-patterns`:
content trimmed, and `testing-patterns` uses Gradle instead of Maven. `frontend-design` is unchanged.
