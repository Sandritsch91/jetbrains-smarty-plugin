# Changelog

## [Unreleased]

## [0.2.11] - 2026-12-21

### Fixed

- The quick fix *Insert {/if}* for an unclosed block puts the closing tag on its own line, indented like the opening tag, no longer behind the last line of the content. What follows the indented content stays outside of the block

## [0.2.10] - 2026-12-21

### Fixed

- Choosing a tag from completion where the IDE has already added the `}` (typing `{` right before another tag, as in `<p>{…}</p>`): the caret is inside the tag, `{include |}`, no longer after it; `{strip}` and other blocks without arguments are no longer torn apart
- Typing the `}` of an opening tag over the one the IDE has added inserts the closing tag too: `<p>{if $a}{/if}</p>`. Also directly inside a block of the same name, where the `{/if}` that follows belongs to the outer `{if}`

## [0.2.9] - 2026-12-21

### Added

- The modifiers `substr`, `strlen`, `round`, `str_repeat`, `mb_wordwrap` and `noprint`, and from Smarty 5 `join`, `split`, `raw`, `isset` and `empty`: completion, hover documentation, and no "Unknown modifier" warning
- PHP functions as modifiers (`{$name|md5}`), with the PHP plugin: all of them complete for Smarty 3 and 4; for Smarty 5, which does not accept them, only those registered with `registerPlugin()`
- Warning for PHP functions used as modifiers without being registered: deprecated since Smarty 4.3, rejected by Smarty 5. Nothing is reported when the Smarty version is unknown, or when modifiers are registered in a way the plugin cannot read (in a loop, by an extension class or a default plugin handler)

### Changed

- Modifiers that only Smarty 5 has are not suggested in Smarty 3 and 4 projects
- Modifiers registered with `registerPlugin()` in libraries (`vendor`) are recognised too

### Fixed

- `explode` shows its parameters in the right order: the value is the separator (`{","|explode:$list}`)

## [0.2.8] - 2026-12-09

### Fixed

- Upper-case word operators (`OR`, `AND`, `EQ`, `NEQ`, `AS`, `TO`, ...) are operators, as in Smarty: `{if ($a eq null OR $b)}` inside parentheses no longer shows "',' or an operator expected"

## [0.2.7] - 2026-12-03

### Added

- Find Usages (Alt+F7) on a `{capture}` name lists its `$smarty.capture.content` uses, in the template, inside double-quoted strings and in the templates that `{extends}` it; also from a use, and for `{foreach}` / `{section}` names. Ctrl+Click on the name in `{capture name="content"}` shows the uses, and the caret on the name or a use highlights them in the file

## [0.2.6] - 2026-12-03

### Added

- Ctrl+Click on the property in `$smarty.foreach.rows.index`, `$smarty.section.i.rownum` or `$row@index` goes to the `{foreach}` or `{section}` of that loop
- Hover / Quick Documentation on loop properties (`$smarty.foreach.rows.index`, `$smarty.section.i.rownum`, `$row@index`) explains what they hold

### Changed

- `$smarty.config.` completion shows the value, `[section]` and file of each variable, like `{#...#}` completion

## [0.2.5] - 2026-12-03

### Added

- Ctrl+Click on the name in `$smarty.config.title` goes to its line in the loaded `.conf` file, like `{#title#}`

## [0.2.4] - 2026-12-02

### Added

- Ctrl+Click on the name in `$smarty.capture.content`, `$smarty.foreach.rows.index` or `$smarty.section.i.rownum` goes to the `{capture}`, `{foreach}` or `{section}` of that name (`default`: the `{capture}` without a name)

## [0.2.3] - 2026-12-02

### Added

- `$smarty.const.` completes the PHP constants of the global namespace (`define()`, `const`), the project's own first; Ctrl+Click and hover documentation on the name. Needs the PHP plugin (bundled in PhpStorm)

## [0.2.2] - 2026-12-02

### Added

- Completion after `$smarty.capture.`, `$smarty.foreach.` and `$smarty.section.` (the names given to those tags in the template and its layouts), `$smarty.foreach.name.` / `$smarty.section.name.` (the loop properties), `$smarty.block.`, `$smarty.config.` (the loaded config variables) and `$smarty.server.`

## [0.2.1] - 2026-12-02

### Added

- Warnings (inspections in *Settings, Editor, Inspections, Smarty*, each can be turned off): attributes that a built-in tag doesn't take (`{foreach from=$a itme=x}`; `{config_load scope=...}` in Smarty 5), `{php}` and `{include_php}` (removed in Smarty 4), a `{function}` defined twice in a template, a `{block}` defined twice in a child template, and text or printed values outside of `{block}`s in a child template, which Smarty does not output

## [0.2.0] - 2026-12-02

### Added

- Syntax errors inside tags: trailing, leading or doubled commas in arguments (`foo($a,)`), unclosed or mismatched brackets, operators without an operand (`{$a +}`, `{if $a &&}`), values without a comma between them (`[1 2]`), broken modifiers (`{$a|}`, `{$a|escape:}`)
- Trailing commas in arrays are reported for Smarty before 5.5; the version is read from `composer.lock` or set in *Settings, Languages & Frameworks, Smarty*
- Errors in the use of built-in tags, as Smarty 4 and 5 report them: branches after `{else}` (`{elseif}` after `{else}`, a second `{foreachelse}`), `{break}` / `{continue}` outside of a loop or with more levels than loops, missing required attributes (`{include}` without `file`, `{assign}` without `var` or `value`, `{section}` without `loop`, ...), values without a name beyond the ones a tag takes, broken loop headers (`{foreach $a as}`, `{for $i = 0}`, `{for $i = 0 to}`), a closing tag with arguments (`{/if $a}`), and assigning to something other than a variable (`{$obj->prop = 1}`)

### Fixed

- A tag in a double-quoted string that starts with a quote (`"{"Name"|t:"app"}"`) no longer ends the string early
- No false JavaScript errors in `{registerJs}` around tags that print a value used as an object (`{$chart}.series`), Smarty comments, and a tag that prints the start of a call (`{$selector}{ldelim} ... {rdelim});`)
- `{ldelim}` and `{rdelim}` inside HTML `<style>` and `<script>` count as the braces they print: no false CSS / JavaScript errors

## [0.1.2] - 2026-11-25

### Fixed

- `{ldelim}` and `{rdelim}` in `{registerJs}` / `{registerCss}` count as the braces they print: no false JavaScript errors, and formatting indents by them
- `{registerJs}` / `{registerCss}`: code inside `{if}`, `{foreach}` and other nested blocks is JavaScript / CSS too (all branches form one script), and formatting indents it
- Formatting `{registerJs}` / `{registerCss}` code that only parses with the template filled in (`{$selector}{ldelim}`) no longer scrambles it, and lines of a multi-line tag in the middle of a code line follow that line's indent

## [0.1.1] - 2026-11-24

### Fixed

- Formatting: multi-line tags inside `{if}`, `{foreach}` and other blocks, such as `{$buttons[] = [ ... ]}`, are indented relative to the tag

## [0.1.0]

First release.

### Added

- Smarty 3/4/5 templates (`.tpl`, `.smarty`) on top of HTML: highlighting, completion, formatting, error checks with quick fixes, folding, brace and tag-pair matching, live templates, TODO comments
- Custom delimiters per project
- Template inheritance: `{block}` name completion, navigation and gutter icons
- `{include}` variables, `{#config#}` variables from `{config_load}` files, the project's Smarty plugins
- Rename of template variables, also where they are passed in
- With the PHP plugin: variables passed from PHP with their types, member completion and navigation, hover documentation, navigation from `render()` to the template
- Yii2: widgets as tags and in configuration arrays, `$app` / `$this`, the yii2-smarty functions and blocks, routes and translations

[Unreleased]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.11...HEAD
[0.2.11]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.10...v0.2.11
[0.2.10]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.9...v0.2.10
[0.2.9]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.8...v0.2.9
[0.2.8]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.7...v0.2.8
[0.2.7]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.6...v0.2.7
[0.2.6]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.5...v0.2.6
[0.2.5]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.4...v0.2.5
[0.2.4]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.3...v0.2.4
[0.2.3]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.2...v0.2.3
[0.2.2]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.1...v0.2.2
[0.2.1]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.2.0...v0.2.1
[0.2.0]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.1.2...v0.2.0
[0.1.2]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/Sandritsch91/jetbrains-smarty-plugin/commits/v0.1.0
