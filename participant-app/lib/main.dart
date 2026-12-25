import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import 'app.dart';
import 'data/firebase_push_messaging.dart';

Future<void> main() async {
  final binding = WidgetsFlutterBinding.ensureInitialized();
  // The web build draws on a canvas. Without this, screen readers find only a
  // button in English that turns accessibility on, instead of the page.
  if (kIsWeb) binding.ensureSemantics();
  runApp(CrowdedApp(push: await FirebasePushMessaging.start()));
}
