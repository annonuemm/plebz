import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../focus/dpad_navigator.dart';
import '../focus/focusable_text_field.dart';
import '../focus/input_mode_tracker.dart';
import '../i18n/strings.g.dart';
import '../mixins/controller_disposer_mixin.dart';
import '../redesign/ocker_type.dart';
import '../theme/mono_tokens.dart';
import '../widgets/app_icon.dart';
import '../widgets/dialog_action_button.dart';
import '../widgets/focusable_list_tile.dart';
import '../widgets/scroll_ink_boundary.dart';
import 'focus_utils.dart';

const _buttonPadding = EdgeInsets.symmetric(horizontal: 18, vertical: 14);
const _buttonShape = StadiumBorder();

final _dialogOwners = <Route<dynamic>, Set<Route<dynamic>>>{};

/// Shows a dialog on the nearest navigator instead of Flutter's default root
/// navigator. Use this for profile/session-owned modal routes so they are
/// disposed when the active profile session is replaced. Ownership is captured
/// when the route is pushed, before the dialog's builder runs.
Future<T?> showScopedDialog<T>({
  required BuildContext context,
  required WidgetBuilder builder,
  bool barrierDismissible = true,
}) {
  assert(debugCheckHasMaterialLocalizations(context));
  final navigator = Navigator.of(context);
  final owner = ModalRoute.of(context);
  final route = DialogRoute<T>(
    context: context,
    builder: builder,
    themes: InheritedTheme.capture(from: context, to: navigator.context),
    barrierColor: DialogTheme.of(context).barrierColor ?? Theme.of(context).dialogTheme.barrierColor ?? Colors.black54,
    barrierDismissible: barrierDismissible,
    traversalEdgeBehavior: TraversalEdgeBehavior.closedLoop,
  );
  if (owner != null) {
    // Snapshot ancestry so descendants remain owned even if their parent dialog
    // completes first and its registration is removed.
    _dialogOwners[route] = {owner, ...?_dialogOwners[owner]};
  }
  return navigator.push(route).whenComplete(() => _dialogOwners.remove(route));
}

/// Cancels only scoped dialogs opened by [owner], including nested dialogs.
///
/// Remove exact routes rather than popping the navigator: another dialog or
/// page may now be above them, and a pending dialog may not have built yet.
void dismissDialogsOwnedBy(Route<dynamic> owner) {
  final dialogs = _dialogOwners.entries
      .where((entry) => entry.value.contains(owner))
      .map((entry) => entry.key)
      .toList();
  for (final dialog in dialogs.reversed) {
    _dialogOwners.remove(dialog);
    if (dialog.isActive) {
      dialog.navigator!.removeRoute(dialog);
    }
  }
}

/// Shows a confirmation dialog with consistent button sizing and autofocus.
/// Returns true if user confirmed, false if cancelled.
Future<bool> showConfirmDialog(
  BuildContext context, {
  required String title,
  required String message,
  required String confirmText,
  String? cancelText,
  bool isDestructive = false,
  String? warning,
}) async {
  final confirmed = await showScopedDialog<bool>(
    context: context,
    builder: (dialogContext) {
      final colorScheme = Theme.of(dialogContext).colorScheme;
      return AlertDialog(
        title: Text(title),
        content: warning == null
            ? Text(message)
            : SingleChildScrollView(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(message),
                    const SizedBox(height: 16),
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: colorScheme.errorContainer,
                        borderRadius: BorderRadius.circular(flatRadius(context, 8)),
                      ),
                      child: Text(warning, style: TextStyle(color: colorScheme.onErrorContainer)),
                    ),
                  ],
                ),
              ),
        actions: [
          DialogActionButton(
            autofocus: true,
            onPressed: () => Navigator.pop(dialogContext, false),
            label: cancelText ?? t.common.cancel,
            style: TextButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
          ),
          DialogActionButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            label: confirmText,
            isPrimary: true,
            style: isDestructive
                ? FilledButton.styleFrom(
                    padding: _buttonPadding,
                    shape: _buttonShape,
                    backgroundColor: colorScheme.error,
                    foregroundColor: colorScheme.onError,
                  )
                : FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
          ),
        ],
      );
    },
  );

  return confirmed ?? false;
}

/// Shows a body of text in full, scrollable with a remote.
///
/// On TV the surrounding screens clamp descriptions to the room they have, and
/// a viewer holding a remote has no way to expand one in place. The scroll view
/// takes focus itself and drives on UP/DOWN, handing the key on at either end
/// so focus can still reach the close button — the same edge-escape rule the
/// text fields use.
///
/// [span] replaces [text] where parts of it need a style of their own.
/// [description] is for a title's or person's description: under "Glas – v2"
/// (Plebz) it stands as large as on the page it was opened from.
Future<void> showFullTextDialog(
  BuildContext context, {
  required String title,
  String text = '',
  InlineSpan? span,
  bool description = false,
}) {
  return showScopedDialog<void>(
    context: context,
    builder: (dialogContext) => _FullTextDialog(
      title: title,
      span: span ?? TextSpan(text: text),
      description: description,
    ),
  );
}

/// [showFullTextDialog] with a choice under the text instead of "Close" —
/// for a question whose answer depends on reading all of it, like an update
/// and its notes. True for [confirmText]; false for [cancelText] or back.
Future<bool> showFullTextConfirmDialog(
  BuildContext context, {
  required String title,
  required InlineSpan span,
  required String confirmText,
  String? cancelText,
}) async {
  final confirmed = await showScopedDialog<bool>(
    context: context,
    builder: (dialogContext) =>
        _FullTextDialog(title: title, span: span, confirmText: confirmText, cancelText: cancelText),
  );
  return confirmed ?? false;
}

class _FullTextDialog extends StatefulWidget {
  const _FullTextDialog({
    required this.title,
    required this.span,
    this.confirmText,
    this.cancelText,
    this.description = false,
  });

  final String title;
  final InlineSpan span;
  final bool description;
  final String? confirmText;
  final String? cancelText;

  @override
  State<_FullTextDialog> createState() => _FullTextDialogState();
}

class _FullTextDialogState extends State<_FullTextDialog> {
  final ScrollController _controller = ScrollController();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  KeyEventResult _handleKey(FocusNode node, KeyEvent event) {
    if (event is KeyUpEvent) return KeyEventResult.ignored;
    final key = event.logicalKey;
    final down = key == LogicalKeyboardKey.arrowDown;
    if (!down && key != LogicalKeyboardKey.arrowUp) return KeyEventResult.ignored;
    if (!_controller.hasClients) return KeyEventResult.ignored;

    final position = _controller.position;
    // At the end of the travel the key belongs to whoever is next, or the
    // dialog would be a trap with no way to its own close button. Within a
    // pixel counts as the end: an animation that stops a fraction short would
    // otherwise keep swallowing the key while moving nothing.
    const edge = 1.0;
    if (down && position.pixels >= position.maxScrollExtent - edge) return KeyEventResult.ignored;
    if (!down && position.pixels <= position.minScrollExtent + edge) return KeyEventResult.ignored;

    final target = (position.pixels + (down ? 120 : -120)).clamp(position.minScrollExtent, position.maxScrollExtent);
    _controller.animateTo(target, duration: const Duration(milliseconds: 120), curve: Curves.easeOut);
    return KeyEventResult.handled;
  }

  @override
  Widget build(BuildContext context) {
    // "Glas – v2" (Plebz): the dialog speaks in the page's own sizes — Material's
    // set the notes nearly twice as large as the text beside them — on the
    // menus' ground, and closes on a button that looks like one.
    final v2 = Theme.of(context).extension<MonoTokens>()?.v2 == true;
    final type = v2 ? OckerType.of(context) : null;
    return AlertDialog(
      title: Text(widget.title),
      titleTextStyle: type?.sectionHeading.copyWith(fontSize: 28 * type.scale),
      backgroundColor: v2 ? Color.alphaBlend(tokens(context).ink(0.09), tokens(context).bg) : null,
      content: SizedBox(
        width: 560,
        child: Focus(
          // A question starts on its answer: the text cannot show that it has
          // focus, so a dialog that opened on it showed no focus at all. UP
          // still reaches the text to scroll it. "Glas – v2" (Plebz): so does
          // a filled close button, which reads as holding focus; OK has to
          // keep that promise.
          autofocus: widget.confirmText == null && !v2,
          onKeyEvent: _handleKey,
          child: SingleChildScrollView(
            controller: _controller,
            child: Text.rich(
              widget.span,
              style:
                  (widget.description ? type?.spotlightSynopsis : type?.synopsis) ??
                  Theme.of(context).textTheme.bodyLarge?.copyWith(height: 1.5),
            ),
          ),
        ),
      ),
      actions: [
        if (widget.confirmText case final confirmText?) ...[
          DialogActionButton(
            onPressed: () => Navigator.pop(context, false),
            label: widget.cancelText ?? t.common.cancel,
            style: TextButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
          ),
          DialogActionButton(
            onPressed: () => Navigator.pop(context, true),
            label: confirmText,
            isPrimary: true,
            autofocus: true,
            style: FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
          ),
        ] else
          DialogActionButton(
            onPressed: () => Navigator.pop(context),
            label: t.common.close,
            isPrimary: v2,
            autofocus: v2,
            style: v2
                ? FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape)
                : TextButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
          ),
      ],
    );
  }
}

/// Shows a non-dismissible loading-spinner dialog. Caller is responsible for
/// closing it via `Navigator.pop(context)` when the work completes.
///
/// `barrierDismissible: false` only blocks the barrier, so the spinner also
/// traps system back. Without that, back would dismiss the spinner and the
/// caller's cleanup pop would land on the route underneath — closing the
/// screen the user was working in.
void showLoadingDialog(BuildContext context) {
  showScopedDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (_) => const PopScope(canPop: false, child: Center(child: CircularProgressIndicator())),
  );
}

/// Single-shot lifecycle handle for a scoped, non-dismissible loading dialog
/// whose owner may finish its work before the dialog's first frame renders.
///
/// [show] schedules the dialog without awaiting it, so callers can start
/// network work concurrently with the dialog's first frame. [dismiss] waits
/// for the dialog to actually mount (or its route to be disposed) before
/// popping, and only pops while the dialog is still the current route — a
/// player route pushed on top is never popped by accident. [dismiss] is
/// idempotent, so a dismiss-before-navigate plus a `finally` safety net pop
/// the dialog exactly once. Create a fresh controller per dialog.
class ScopedLoadingDialogController {
  BuildContext? _dialogContext;
  bool _visible = false;
  Completer<void>? _ready;

  /// True from [show] until the dialog is dismissed or its route disposed.
  bool get isVisible => _visible;

  /// Completes once the dialog's first frame has built or its route has been
  /// disposed, whichever comes first. Null before [show].
  Future<void>? get ready => _ready?.future;

  /// Push the dialog on the nearest scoped navigator without awaiting it.
  /// [onDisposed] fires when the dialog route completes for any reason:
  /// programmatic pop, back navigation, or scoped route disposal.
  void show(BuildContext context, {required WidgetBuilder builder, VoidCallback? onDisposed}) {
    final ready = Completer<void>();
    _visible = true;
    _ready = ready;
    unawaited(
      showScopedDialog<void>(
        context: context,
        barrierDismissible: false,
        builder: (dialogContext) {
          _dialogContext = dialogContext;
          if (!ready.isCompleted) ready.complete();
          return builder(dialogContext);
        },
      ).whenComplete(() {
        _visible = false;
        if (!ready.isCompleted) ready.complete();
        onDisposed?.call();
      }),
    );
  }

  /// Dismiss the dialog. Safe to call before the first frame: waits for the
  /// dialog to mount so the pop cannot land on another route.
  Future<void> dismiss() async {
    if (!_visible) return;
    await _ready?.future;
    if (!_visible) return;
    final dialogContext = _dialogContext;
    if (dialogContext == null || !dialogContext.mounted) {
      _visible = false;
      return;
    }
    // Only pop while the dialog is still the current route to avoid
    // accidentally popping the player or the initiating screen.
    final route = ModalRoute.of(dialogContext);
    if (route?.isCurrent ?? false) {
      Navigator.of(dialogContext).pop();
    }
    _visible = false;
  }
}

/// Shows the server-side 403 modal: the server refused this account or
/// connection. Never relay the refusal's response body: Plex's names a paid
/// plan, which the app must not advertise (#2510).
Future<void> showPlaybackNotAllowedDialog(BuildContext context) async {
  await showScopedDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (ctx) => AlertDialog(
      title: Text(t.messages.playbackNotAllowedTitle),
      content: Text(t.messages.playbackNotAllowedBody),
      actions: [
        DialogActionButton(
          autofocus: true,
          onPressed: () => Navigator.of(ctx).pop(),
          label: t.common.close,
          isPrimary: true,
          style: FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
        ),
      ],
    ),
  );
}

/// Shows the server-side 500 modal (bandwidth/transcoding limit rejection).
///
/// With [offerTranscode] it also offers to have the server transcode the item
/// instead; returns true only when the viewer picks that. Close keeps the
/// focus, so nothing changes unless the viewer chooses.
Future<bool> showServerLimitDialog(BuildContext context, {bool offerTranscode = false}) async {
  final transcode = await showScopedDialog<bool>(
    context: context,
    barrierDismissible: false,
    builder: (ctx) => AlertDialog(
      title: Text(t.messages.serverLimitTitle),
      content: Text(t.messages.serverLimitBody),
      actions: [
        DialogActionButton(
          autofocus: true,
          onPressed: () => Navigator.of(ctx).pop(false),
          label: t.common.close,
          isPrimary: !offerTranscode,
          style: offerTranscode
              ? TextButton.styleFrom(padding: _buttonPadding, shape: _buttonShape)
              : FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
        ),
        if (offerTranscode)
          DialogActionButton(
            onPressed: () => Navigator.of(ctx).pop(true),
            label: t.messages.serverLimitTranscode,
            isPrimary: true,
            style: FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
          ),
      ],
    ),
  );
  return transcode ?? false;
}

/// Shows the server-side 404 modal: the item exists but the server cannot read
/// the file behind it, so nothing client-side can recover the playback.
Future<void> showMediaUnreadableDialog(BuildContext context) async {
  await showScopedDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (ctx) => AlertDialog(
      title: Text(t.messages.mediaUnreadableTitle),
      content: Text(t.messages.mediaUnreadableBody),
      actions: [
        DialogActionButton(
          autofocus: true,
          onPressed: () => Navigator.of(ctx).pop(),
          label: t.common.close,
          isPrimary: true,
          style: FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
        ),
      ],
    ),
  );
}

/// Shows the server-side 503 modal: the server kept refusing to serve the
/// stream for the whole open-phase watchdog window, so the reconnect loop is
/// not going to start this playback (#1830).
Future<void> showServerBusyDialog(BuildContext context) async {
  await showScopedDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (ctx) => AlertDialog(
      title: Text(t.messages.serverBusyTitle),
      content: Text(t.messages.serverBusyBody),
      actions: [
        DialogActionButton(
          autofocus: true,
          onPressed: () => Navigator.of(ctx).pop(),
          label: t.common.close,
          isPrimary: true,
          style: FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
        ),
      ],
    ),
  );
}

/// Shows a delete confirmation dialog.
/// Convenience wrapper around [showConfirmDialog] with destructive styling.
Future<bool> showDeleteConfirmation(
  BuildContext context, {
  required String title,
  required String message,
  String? confirmText,
  String? warning,
}) {
  return showConfirmDialog(
    context,
    title: title,
    message: message,
    confirmText: confirmText ?? t.common.delete,
    isDestructive: true,
    warning: warning,
  );
}

/// Shows a confirmation whose destructive side effect is opt-in through one
/// switch that starts off. Returns null when cancelled, otherwise the switch
/// value. The confirm button takes the error colour when [isDestructive], or
/// once the switch is on.
Future<bool?> showConfirmWithSwitchDialog(
  BuildContext context, {
  required String title,
  required String message,
  required String confirmText,
  required String switchTitle,
  String? switchSubtitle,
  bool isDestructive = false,
  Key? switchKey,
}) {
  var switchValue = false;
  return showScopedDialog<bool>(
    context: context,
    builder: (dialogContext) {
      return StatefulBuilder(
        builder: (context, setState) {
          final colorScheme = Theme.of(context).colorScheme;
          return AlertDialog(
            title: Text(title),
            content: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(message),
                const SizedBox(height: 12),
                FocusableSwitchListTile(
                  key: switchKey,
                  value: switchValue,
                  onChanged: (value) => setState(() => switchValue = value),
                  title: Text(switchTitle),
                  subtitle: switchSubtitle == null ? null : Text(switchSubtitle),
                  contentPadding: EdgeInsets.zero,
                ),
              ],
            ),
            actions: [
              DialogActionButton(
                autofocus: true,
                onPressed: () => Navigator.pop(dialogContext),
                label: t.common.cancel,
                style: TextButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
              ),
              DialogActionButton(
                onPressed: () => Navigator.pop(dialogContext, switchValue),
                label: confirmText,
                isPrimary: true,
                style: isDestructive || switchValue
                    ? FilledButton.styleFrom(
                        padding: _buttonPadding,
                        shape: _buttonShape,
                        backgroundColor: colorScheme.error,
                        foregroundColor: colorScheme.onError,
                      )
                    : FilledButton.styleFrom(padding: _buttonPadding, shape: _buttonShape),
              ),
            ],
          );
        },
      );
    },
  );
}

/// Shows a text input dialog and returns validated submitted text.
///
/// Returns `null` when the dialog is cancelled or dismissed. Validation errors
/// are shown in the field and keep the dialog open, so a non-null result always
/// represents an explicit, valid submission.
Future<String?> showTextInputDialog(
  BuildContext context, {
  required String title,
  required String labelText,
  String? hintText,
  String? initialValue,
  String? confirmText,
  TextInputType? keyboardType,
  List<TextInputFormatter>? inputFormatters,
  String? Function(String)? validator,
  bool allowEmpty = false,
  bool multiline = false,
  bool obscureText = false,
  String? message,
}) {
  return showScopedDialog<String>(
    context: context,
    builder: (context) => _TextInputDialog(
      title: title,
      message: message,
      labelText: labelText,
      hintText: hintText,
      initialValue: initialValue,
      confirmText: confirmText,
      keyboardType: keyboardType,
      inputFormatters: inputFormatters,
      validator: validator,
      allowEmpty: allowEmpty,
      multiline: multiline,
      obscureText: obscureText,
    ),
  );
}

class _TextInputDialog extends StatefulWidget {
  final String title;

  /// A line above the field saying what to type, when the title alone does not.
  final String? message;
  final String labelText;
  final String? hintText;
  final String? initialValue;
  final String? confirmText;
  final TextInputType? keyboardType;
  final List<TextInputFormatter>? inputFormatters;
  final String? Function(String)? validator;
  final bool allowEmpty;
  final bool multiline;
  final bool obscureText;

  const _TextInputDialog({
    required this.title,
    this.message,
    required this.labelText,
    required this.hintText,
    this.initialValue,
    this.confirmText,
    this.keyboardType,
    this.inputFormatters,
    this.validator,
    this.allowEmpty = false,
    this.multiline = false,
    this.obscureText = false,
  }) : assert(!multiline || !obscureText, 'A text input dialog cannot be both multiline and obscure.');

  @override
  State<_TextInputDialog> createState() => _TextInputDialogState();
}

class _TextInputDialogState extends State<_TextInputDialog> with ControllerDisposerMixin {
  late final TextEditingController _controller;
  final _fieldFocusNode = FocusNode(debugLabel: 'TextInputField');
  final _cancelFocusNode = FocusNode(debugLabel: 'TextInputCancel');
  final _saveFocusNode = FocusNode(debugLabel: 'TextInputSave');
  String? _errorText;

  @override
  void initState() {
    super.initState();
    _controller = createTextEditingController(text: widget.initialValue);
  }

  @override
  void dispose() {
    _fieldFocusNode.dispose();
    _cancelFocusNode.dispose();
    _saveFocusNode.dispose();
    super.dispose();
  }

  String? _validate(String text) {
    if (text.isEmpty && !widget.allowEmpty) return t.addServer.required;
    return widget.validator?.call(text);
  }

  void _submit() {
    final text = _controller.text;
    final errorText = _validate(text);
    if (errorText != null) {
      setState(() => _errorText = errorText);
      return;
    }
    Navigator.pop(context, text);
  }

  void _handleChanged(String text) {
    if (_errorText == null) return;
    setState(() => _errorText = _validate(text));
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(widget.title),
      content: switch (widget.message) {
        final message? => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(message),
            const SizedBox(height: 16),
            widget.multiline ? SizedBox(width: 400, child: textField) : textField,
          ],
        ),
        null => widget.multiline ? SizedBox(width: 400, child: textField) : textField,
      },
      actions: [
        DialogActionButton(
          focusNode: _cancelFocusNode,
          onPressed: () => Navigator.pop(context),
          onNavigateRight: _saveFocusNode.requestFocus,
          label: t.common.cancel,
        ),
        DialogActionButton(
          onPressed: _submit,
          label: widget.confirmText ?? t.common.save,
          focusNode: _saveFocusNode,
          onNavigateLeft: _cancelFocusNode.requestFocus,
        ),
      ],
    );
  }

  Widget get textField {
    return FocusableTextField(
      controller: _controller,
      focusNode: _fieldFocusNode,
      autofocus: true,
      tvTextInputPresentation: widget.multiline
          ? TvTextInputPresentation.flutterOverlay
          : TvTextInputPresentation.automatic,
      decoration: InputDecoration(labelText: widget.labelText, hintText: widget.hintText, errorText: _errorText),
      keyboardType: widget.keyboardType ?? (widget.multiline ? TextInputType.multiline : null),
      inputFormatters: widget.inputFormatters,
      textInputAction: widget.multiline ? TextInputAction.newline : TextInputAction.done,
      obscureText: widget.obscureText,
      maxLines: widget.multiline ? 8 : 1,
      minLines: widget.multiline ? 3 : 1,
      onChanged: _handleChanged,
      onNavigateDown: _saveFocusNode.requestFocus,
      onSubmitted: widget.multiline ? null : (_) => _saveFocusNode.requestFocus(),
    );
  }
}

/// Shows a simple option picker dialog with focusable items for TV/keyboard navigation.
/// Returns the selected value, or null if cancelled. Each option's [icon] may
/// be `null` to render a label-only row (useful when the choices are variants
/// of the same thing and a repeated icon would just be noise).
/// Optional persistent toggle rendered above the option rows. Its state is held
/// by the dialog (toggling does not pop), and [onChanged] mirrors the new value
/// out so the caller can read it once an option row is picked.
typedef OptionPickerToggle = ({String label, IconData? icon, bool value, ValueChanged<bool> onChanged});

Future<T?> showOptionPickerDialog<T>(
  BuildContext context, {
  required String title,
  required List<({IconData? icon, String label, T value})> options,
  Future<T?> Function(T value)? onBeforeClose,
  OptionPickerToggle? toggle,
}) {
  final focusFirstItem = InputModeTracker.isKeyboardMode(context, listen: false);
  return showScopedDialog<T>(
    context: context,
    builder: (context) => _OptionPickerDialog<T>(
      title: title,
      options: options,
      focusFirstItem: focusFirstItem,
      onBeforeClose: onBeforeClose,
      toggle: toggle,
    ),
  );
}

class _OptionPickerDialog<T> extends StatefulWidget {
  final String title;
  final List<({IconData? icon, String label, T value})> options;
  final bool focusFirstItem;
  final Future<T?> Function(T value)? onBeforeClose;
  final OptionPickerToggle? toggle;

  const _OptionPickerDialog({
    required this.title,
    required this.options,
    this.focusFirstItem = false,
    this.onBeforeClose,
    this.toggle,
  });

  @override
  State<_OptionPickerDialog<T>> createState() => _OptionPickerDialogState<T>();
}

class _OptionPickerDialogState<T> extends State<_OptionPickerDialog<T>> {
  late final FocusNode _initialFocusNode;
  late bool _toggleValue;

  @override
  void initState() {
    super.initState();
    _initialFocusNode = FocusNode(debugLabel: 'OptionPickerInitialFocus');
    _toggleValue = widget.toggle?.value ?? false;
    if (widget.focusFirstItem) {
      FocusUtils.requestFocusAfterBuild(this, _initialFocusNode);
    }
  }

  @override
  void dispose() {
    _initialFocusNode.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    // Opened by a held SELECT (a channel's or a group's menu), the dialog
    // takes focus while the key is still down: the remote's repeats and its
    // release would activate the first row before the menu was even seen.
    // Whoever armed the suppressor for that press gets it swallowed here.
    return Focus(
      canRequestFocus: false,
      skipTraversal: true,
      onKeyEvent: (_, event) =>
          SelectKeyUpSuppressor.consumeIfSuppressed(event) ? KeyEventResult.handled : KeyEventResult.ignored,
      child: _buildDialog(context),
    );
  }

  Widget _buildDialog(BuildContext context) {
    const rowPadding = EdgeInsets.symmetric(horizontal: 12, vertical: 4);
    const rowHorizontalTitleGap = 8.0;
    const rowMinLeadingWidth = 24.0;
    final toggle = widget.toggle;
    void updateToggle(bool value) {
      setState(() => _toggleValue = value);
      toggle?.onChanged(value);
    }

    return SimpleDialog(
      title: Text(widget.title),
      insetPadding: const EdgeInsets.symmetric(horizontal: 8, vertical: 24),
      constraints: const BoxConstraints(minWidth: 304),
      contentPadding: const EdgeInsets.symmetric(vertical: 8),
      children: [
        // SimpleDialog owns the scroll view, so the ink boundary goes inside it.
        ScrollInkBoundary(
          child: Column(
            mainAxisSize: .min,
            crossAxisAlignment: .stretch,
            children: [
              if (toggle != null)
                MergeSemantics(
                  child: FocusableListTile(
                    title: Row(
                      children: [
                        if (toggle.icon != null) ...[
                          AppIcon(toggle.icon!, fill: 1, size: 24),
                          const SizedBox(width: rowHorizontalTitleGap),
                        ],
                        Expanded(
                          child: Text(
                            toggle.label,
                            style: Theme.of(context).textTheme.bodyLarge,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                          ),
                        ),
                        const SizedBox(width: rowHorizontalTitleGap),
                        ExcludeFocus(
                          child: Switch(value: _toggleValue, onChanged: updateToggle),
                        ),
                      ],
                    ),
                    contentPadding: rowPadding,
                    onTap: () => updateToggle(!_toggleValue),
                  ),
                ),
              ...List.generate(widget.options.length, (index) {
                final option = widget.options[index];
                final icon = option.icon;
                return FocusableListTile(
                  focusNode: index == 0 && widget.focusFirstItem ? _initialFocusNode : null,
                  leading: icon != null ? AppIcon(icon, fill: 1, size: 24) : null,
                  title: Text(option.label, style: Theme.of(context).textTheme.bodyLarge),
                  contentPadding: rowPadding,
                  horizontalTitleGap: rowHorizontalTitleGap,
                  minLeadingWidth: rowMinLeadingWidth,
                  onTap: () async {
                    if (widget.onBeforeClose != null) {
                      final result = await widget.onBeforeClose!(option.value);
                      if (context.mounted) Navigator.pop(context, result);
                    } else {
                      Navigator.pop(context, option.value);
                    }
                  },
                );
              }),
            ],
          ),
        ),
      ],
    );
  }
}
