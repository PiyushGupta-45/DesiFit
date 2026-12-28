import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

import '../state.dart';
import 'glass.dart';

class StepSummary extends StatelessWidget {
  const StepSummary({super.key, this.day, this.hero = false});
  final DateTime? day;
  final bool hero;

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final date = day ?? DateTime.now();
    final steps = state.stepsOn(date);
    if (state.stepSupported == null ||
        (!hero &&
            steps == 0 &&
            (!state.stepEnabled || !sameDay(date, DateTime.now())))) {
      return const SizedBox.shrink();
    }
    final enable = hero && state.stepSupported! && !state.stepRequested;
    final color = hero ? Colors.white : C.mint;
    final label = enable
        ? 'Enable step tracking'
        : hero && state.stepRequested && !state.stepEnabled
            ? '$steps steps · Reconnecting'
        : !state.stepSupported! && steps == 0
            ? 'Step sensor unavailable'
            : '$steps steps  ~ ${state.stepCalories(date).round()} kcal';
    final row = Row(children: [
      Icon(Icons.directions_walk_rounded, color: color, size: hero ? 18 : 24),
      const SizedBox(width: 5),
      Flexible(
          child: FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(label,
                  style: t(hero ? 14 : 16, w: FontWeight.w800, color: color)))),
    ]);
    if (!hero) {
      return Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: GlassCard(child: row));
    }
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: enable ? state.enableSteps : () => _showStatus(context),
      child:
          Padding(padding: const EdgeInsets.symmetric(vertical: 6), child: row),
    );
  }

  void _showStatus(BuildContext context) {
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (sheet) {
        final state = sheet.watch<AppState>();
        return SafeArea(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(22),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Background steps', style: Theme.of(sheet).textTheme.titleLarge),
                const SizedBox(height: 12),
                Text(state.stepEnabled
                    ? 'Step sensor connected'
                    : state.stepRequested
                        ? 'Sensor disconnected. DesiFit will retry automatically.'
                        : 'Step tracking is off. Check Physical activity permission.'),
                const SizedBox(height: 12),
                const Text('If steps stop after closing the app, allow background battery use and Auto-start in your phone settings.'),
                TextButton(
                  onPressed: () => state.openStepSettings(),
                  child: const Text('Open app settings'),
                ),
                if (state.stepRequested && !state.stepAlarmAllowed) ...[
                  const Text('Optional: allow Alarms & reminders for faster recovery after closing DesiFit.'),
                  TextButton(
                    onPressed: () => state.openStepSettings(alarm: true),
                    child: const Text('Open alarm settings'),
                  ),
                ],
              ],
            ),
          ),
        );
      },
    );
  }
}
