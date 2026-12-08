import 'package:flutter/material.dart';

import 'app.dart';
import 'data/firebase_push_messaging.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(CrowdedApp(push: await FirebasePushMessaging.start()));
}
