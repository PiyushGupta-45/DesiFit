import 'dart:ui' show AppLifecycleState;

import 'package:desi_fit/state.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets('steps refresh immediately, then every five seconds while visible',
      (tester) async {
    const channel = MethodChannel('desifit/steps');
    final messenger = tester.binding.defaultBinaryMessenger;
    final today = DateTime.now();
    final key = today.toIso8601String().split('T').first;
    var reads = 0;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method != 'read') throw MissingPluginException();
      return {'enabled': true, 'supported': true, key: ++reads * 100};
    });
    final state = AppState();
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    state.syncStepsOnHomeMount();
    await tester.pump();
    expect(state.stepsOn(today), 100);
    await tester.pump(const Duration(seconds: 4));
    expect(reads, 1);
    await tester.pump(const Duration(seconds: 1));
    expect(state.stepsOn(today), 200);
    expect(state.stepCalories(today), 8);
    state.syncStepsOnHomeMount();
    await tester.pump();
    expect(reads, 3);
    await tester.pump(const Duration(seconds: 5));
    expect(reads, 4);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.hidden);
    await tester.pump(const Duration(seconds: 10));
    expect(reads, 4);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pump();
    expect(reads, 5);
    state.dispose();
    messenger.setMockMethodCallHandler(channel, null);
  });
}
