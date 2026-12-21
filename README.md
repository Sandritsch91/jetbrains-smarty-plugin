# Smarty Templates for IntelliJ IDEA

An IntelliJ Platform plugin for Smarty 3/4/5 templates (`.tpl`, `.smarty`).

## Features

| Area | What you get |
|---|---|
| Highlighting | Smarty tags, variables, modifiers, attributes, strings, operators, `{* comments *}` on top of full HTML/CSS/JS highlighting. Inside double-quoted strings, embedded `$variables`, `` `$backtick.expressions` `` and `{$tags\|modifiers}` are highlighted like code. Colors are configurable in *Settings, Editor, Color Scheme, Smarty*. |
| Completion | Tag names (block tags insert their `{/tag}`), closing tags (innermost open block first), attributes per tag, modifiers (with the PHP plugin also PHP functions, for Smarty 3 and 4), `$variables` used or assigned in the file or passed by `{include file="…" name=$value}` in other templates (Ctrl+Click goes to the include), `$smarty.*` and the names below it (`$smarty.capture.content`, `$smarty.foreach.rows.iteration`, `$smarty.config.title`, `$smarty.block.child`; with the PHP plugin the PHP constants after `$smarty.const.`), `@iteration`-style loop properties (Ctrl+Click on a property goes to its `{foreach}` / `{section}`), `{#config#}` variables from the files loaded with `{config_load}` in the template or its layouts (Ctrl+Click on `{#title#}` or `$smarty.config.title` opens the line in the `.conf` file). All functions, blocks and modifiers of the yii2-smarty extension are included: `{url}`, `{path}`, `{use}` (with `as`), `{set}`, `{meta}`, `{js}`, `{registerJsFile}`, `{registerCssFile}`, the blocks `{title}`, `{description}`, `{registerJs}`, `{registerCss}` and the `void` modifier. The content of `{registerJs}` is edited as JavaScript and of `{registerCss}` as CSS (highlighting, completion, inspections); Smarty tags inside stay Smarty. |
| Formatting | *Reformat Code* formats the HTML and indents Smarty block bodies (`{if}`, `{foreach}`, `{block}`, custom block plugins) together with it. Inside tags it normalises spacing (`{if $a==1}` → `{if $a == 1}`, `{include file="x"   title=$t }` → `{include file="x" title=$t}`, `{$a \| escape}` → `{$a\|escape}`) and indents multi-line tags: continuation lines one level, the contents of `[...]` / `(...)` one more. Line breaks are kept; modifier arguments, `$var=` assignments and `.` are left as written. The code in `{registerJs}` / `{registerCss}` is formatted by the JavaScript / CSS formatter with your code style, also around Smarty tags in it (`var id = {$model->id};`). |
| Errors | Unclosed blocks (quick fix: insert the closing tag), stray closing tags (quick fix: remove), misplaced `{else}` / `{elseif}` / `{foreachelse}`, `{if}` without a condition. Syntax errors inside tags: commas in arguments (`foo($a,)`), unclosed or mismatched brackets, operators without an operand (`{$a +}`), values without a comma between them (`[1 2]`), broken modifiers (`{$a|}`, `{$a|escape:}`), and trailing commas in arrays before Smarty 5.5 (the version comes from `composer.lock` or *Settings, Languages & Frameworks, Smarty*). Errors in the use of built-in tags: `{elseif}` or `{else}` after `{else}`, `{break}` / `{continue}` outside of a loop, missing required attributes (`{include}` without `file`, `{assign}` without `var` or `value` ...), broken loop headers (`{foreach $a as}`, `{for $i = 0}`), closing tags with arguments (`{/if $a}`), assigning to something other than a variable (`{$obj->prop = 1}`). |
| Warnings | Inspections in *Settings, Editor, Inspections, Smarty*: attributes that a built-in tag doesn't take (`{foreach from=$a itme=x}`; `{config_load scope=...}` in Smarty 5), `{php}` and `{include_php}` (removed in Smarty 4), a `{function}` defined twice in a template, a `{block}` defined twice in a child template, text or printed values outside of `{block}`s in a child template (Smarty does not output them). PHP functions used as modifiers without `registerPlugin()` (`{$name|md5}`): deprecated since Smarty 4.3, rejected by Smarty 5 (needs the PHP plugin). Optional, off by default: *Unknown tag or modifier*: tags and modifiers that are neither built in, nor project plugins, `{function}` definitions or `{use}` classes. |
| Editing | Live templates (`if`, `ife`, `fe`, `fek`, `block`, `cap`, `lit`, `strip`, `cmt`, `inc`, `ext`, `as`; the ones wrapping content also in *Surround With*, Ctrl+Alt+J). `{* TODO … *}` comments show up in the TODO window. Shift+F6 on a `$variable` renames it in the template (also in `assign="…"` definitions and `"…$var…"` strings) and where it is passed in: the key of the PHP render call, `compact()`, `assign()` or the attribute of `{include}`; the caret on a variable highlights its occurrences. Typing `}` on an opening block tag inserts the closing tag. Typing `{/` completes the innermost open block. Enter between `{if}` and `{/if}` splits them onto separate lines. *Comment with Block Comment* uses `{* *}`. Folding of blocks and comments. Brace matching, and highlighting of the matching `{if}`/`{else}`/`{/if}` when the caret is on a tag name. |
| Navigation | Ctrl+Click on paths in `{include}` / `{extends}` / `{config_load}`. Find Usages (Alt+F7) on a `{capture}`, `{foreach}` or `{section}` name (or on `$smarty.capture.content`) lists its uses in the template and the templates extending it; Ctrl+Click on the name in the tag shows them too. Template inheritance: in a template that `{extends}` a layout, `{block name="…"}` completes the block names of the layouts above it, Ctrl+Click on the name opens the block it overrides, and gutter icons link a block to the block it overrides and to the blocks overriding it in child templates. Paths resolve against the template's folder and every parent folder up to the content root, which approximates Smarty's `template_dir`. |
| Documentation | Hover / Quick Documentation (Ctrl+Q): Smarty tags and modifiers show their syntax and description, loop properties (`$smarty.foreach.rows.index`, `$row@index`) what they hold; with the PHP plugin, classes, members, widget attributes and configuration keys show PHP's own documentation, and `$variables` the documentation of their class. |
| PHP | With the PHP plugin installed (bundled in PhpStorm), variables passed in from PHP are completed with their type, and Ctrl+Click goes to where they are passed. Recognised: Yii2 `$this->render('index', ['user' => $user])` (also `renderPartial`, `renderAjax`, `renderFile`, `compact('user')`; view names resolve against `views/<controller-id>/`, the calling view, `//path` and `@alias/path`) and Smarty `$smarty->assign(...)` + `display()`/`fetch()` in the same function. `$user->` completes public fields, methods and Yii getters (`getFullName()` as `fullName`), also along chains like `$user->profile->city` and for `{foreach $users as $u}` items; Ctrl+Click on a member opens its PHP declaration. Variables passed by `{$this->render('_form', [...])}` or `{include file="_form.tpl" model=$model}` in another template are known in `_form.tpl` too, with their type. Classes imported with Yii's `{use class="yii\bootstrap5\Html"}` (or global ones like `Yii`) complete their public static methods and constants after `Html::`; Ctrl+Click works on the class name, the member and the `use` string. Widgets used as tags (`{Select2 ...}`, `{ActiveForm}...{/ActiveForm}` after `{use class="..." type="function\|block"}`): attributes complete the widget's public properties and setters (`setTheme()` as `theme`), and so do the keys of a widget configuration array (`Select2::widget([...])`, `ActiveForm::begin([...])`, `->widget(Select2::class, [...])`); Ctrl+Click on the tag name opens the class, on an attribute its property or setter. Inside `{ActiveForm assign="form"}...{/ActiveForm}`, `$form` has the widget's type. In Yii projects every template knows `$app` (`yii\web\Application`) and `$this` (`yii\web\View`). Ctrl+Click on the view name in `render('_form', ...)` opens the template, in templates and in PHP controllers (also on `$smarty->display('page.tpl')`). Ctrl+Click on a variable defined in the template (`assign="form"`, `{assign var="x"}`, `{foreach $a as $x}`) goes to its definition. |
| Yii routes | In `{url route="…"}`, `{path route="…"}`, `Url::to(['…'])` and `Url::toRoute('…')`, routes complete from the project's controllers (`actionSendMail()` → `send-mail`, plus the keys of `actions()`); routes of the template's own controller are offered without the controller id first. Ctrl+Click opens the action. |
| Yii translations | In `{'Text'\|t:'category'}` and `Yii::t('category', 'Text')`, messages complete from Gettext `.po` files (category = `msgctxt`) and PHP message files (`messages/<lang>/<category>.php`), showing their translations; categories complete too. Ctrl+Click goes to the translations, hover shows them in all languages. |
| Custom plugins | The project's plugin files (`function.greet.php`, `block.box.php`, `modifier.money.php`, also `compiler.*`) and, with the PHP plugin, `$smarty->registerPlugin('function', 'hello', ...)` calls (also with `Smarty::PLUGIN_*` and `[Class::class, 'method']` callbacks): their tags and modifiers complete (block tags insert `{/box}`), Ctrl+Click opens the plugin file or callback, and hover shows the PHP function's documentation. |
| Delimiters | Custom `left_delimiter` / `right_delimiter` (e.g. `{{` `}}` or `<!--{` `}-->`) are set per project in *Settings, Languages & Frameworks, Smarty* and stored in `.idea/smarty.xml`. Highlighting, parsing, comments (`{{* *}}`), `{{literal}}`, auto-closing, completion and formatting follow them. |
| Other | *New, Smarty Template* action. The template data language can be changed in *Settings, Languages & Frameworks, Template Data Languages*. |

Smarty's auto-literal rule is respected: `{` followed by whitespace is plain text, so inline JS/CSS works without `{literal}`.

## Building

Requires a JDK 21+ in `JAVA_HOME` (the runtime bundled with IntelliJ IDEA, its `jbr` folder, works).

```powershell
.\gradlew.bat buildPlugin     # -> build\distributions\jetbrains-smarty-plugin-0.1.0.zip
.\gradlew.bat test            # headless tests
.\gradlew.bat runIde          # sandbox IDE with the plugin installed
```

By default the build downloads IntelliJ IDEA `platformVersion` from `gradle.properties` once (about 1.5 GB).
To build against an IDE you already have installed instead, set `platformLocalPath` for your machine only,
for example in `~/.gradle/gradle.properties`:

```properties
platformLocalPath=C:/Program Files/JetBrains/IntelliJ IDEA
```

### PhpStorm

The plugin only depends on the platform and XML modules, so it runs in PhpStorm and other IDEs with HTML support (WebStorm, ...).

```powershell
.\gradlew.bat test -PplatformLocalPath= -PplatformType=PS   # run the tests inside PhpStorm (downloads it once)
.\gradlew.bat test -PwithoutPhp                             # run the tests with the PHP plugin disabled (WebStorm, IDEA without PHP)
.\gradlew.bat test -PplatformVersion=2024.3                 # run the tests in the oldest supported version
.\gradlew.bat verifyPlugin                                  # JetBrains Plugin Verifier: PhpStorm and IDEA 2024.3, 2026.2, 2026.3
```

GitHub Actions runs the tests and builds the zip on every push; the verifier runs on demand (*Actions, Build, Run workflow, verify*).

Install the zip in the IDE via *Settings, Plugins, ⚙, Install Plugin from Disk…*

## Limitations

- Delimiters are configured, not detected: set them in the project settings to match your Smarty configuration.
- PHP-side variables are found by matching render/assign calls to the template path; other ways of passing variables (custom renderers, `$view->params`, variables assigned in a different function than `display()`) are not followed.
- JetBrains ships its own *Smarty* plugin (bundled in PhpStorm, optional in IntelliJ IDEA Ultimate). Both register `.tpl`; when both are enabled this plugin takes `.tpl` and the IDE may show a notice about the reassignment. To go back, pick *Smarty* for `*.tpl` in *Settings, Editor, File Types*, or disable one of the plugins.

## Layout

```
src/main/kotlin/com/smartyplugin/   (Kotlin; tests in src/test/kotlin)
  lang/         language, file type, view provider (Smarty + HTML trees), tag/modifier registry
  lexer/        hand-written restartable lexer and token types
  parser/       PsiBuilder parser: blocks, tags, attributes, modifiers
  psi/          PSI classes, string literal with file references, utilities
  highlighting/ syntax highlighter, layered HTML highlighter, color settings page
  editor/       annotator, folding, commenter, brace matcher, typing/enter handlers, tag-pair highlight
  completion/   completion contributor
  formatter/    template-language formatter on top of the HTML formatter
  actions/      "New Smarty Template" action
```

## Releasing

Versions are released from tags by GitHub Actions (`.github/workflows/release.yml`): the workflow runs the tests,
signs the plugin, publishes it to JetBrains Marketplace and creates a GitHub release with the signed zip.
The Marketplace change notes are the version's section of `CHANGELOG.md`.

One-time setup:

1. Sign in to [JetBrains Marketplace](https://plugins.jetbrains.com/) and upload the first version by hand
   (*Upload plugin*, the zip from `.\gradlew.bat buildPlugin`); Marketplace only accepts updates through the API.
2. Create a signing certificate:
   ```shell
   openssl genpkey -aes-256-cbc -algorithm RSA -out private_encrypted.pem -pkeyopt rsa_keygen_bits:4096
   openssl rsa -in private_encrypted.pem -out private.pem
   openssl req -key private.pem -new -x509 -days 3650 -out chain.crt
   ```
3. Create a Marketplace token (*Profile, My Tokens*).
4. In the GitHub repository, *Settings, Secrets and variables, Actions*, add `CERTIFICATE_CHAIN` (contents of
   `chain.crt`), `PRIVATE_KEY` (contents of `private.pem`), `PRIVATE_KEY_PASSWORD` and `PUBLISH_TOKEN`.
   Keep the key files out of the repository.

Each release:

1. Move the entries under `[Unreleased]` in `CHANGELOG.md` to a new version section (`.\gradlew.bat patchChangelog`
   does this for `pluginVersion`) and set `pluginVersion` in `gradle.properties`.
2. Commit, then tag and push: `git tag v0.2.0`, `git push origin master v0.2.0`.

## License

[MIT](LICENSE)
