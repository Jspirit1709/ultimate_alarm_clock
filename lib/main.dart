import 'dart:async';

import 'package:audioplayers/audioplayers.dart';
import 'package:flutter/material.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:firebase_core/firebase_core.dart';
import 'package:flutter/services.dart';
import 'package:get/get.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:ultimate_alarm_clock/app/data/providers/get_storage_provider.dart';
import 'package:ultimate_alarm_clock/app/modules/settings/controllers/theme_controller.dart';
import 'package:sqflite/sqflite.dart';
import 'package:ultimate_alarm_clock/app/utils/language.dart';
import 'package:ultimate_alarm_clock/app/utils/constants.dart';
import 'package:ultimate_alarm_clock/app/utils/custom_error_screen.dart';
import 'app/routes/app_pages.dart';

Locale? loc;

void main() async {
  WidgetsFlutterBinding.ensureInitialized();

  String? initError;
  String? initStackTrace;

  try {
    tzdata.initializeTimeZones();
    await Permission.notification.isDenied.then((value) {
      if (value) {
        Permission.notification.request();
      }
    });

    await Firebase.initializeApp().timeout(
      const Duration(seconds: 15),
      onTimeout: () {
        throw TimeoutException('Firebase initialization timed out after 15 seconds');
      },
    );

    await Get.putAsync(() => GetStorageProvider().init());

    final storage = Get.find<GetStorageProvider>();
    loc = await storage.readLocale();

    final ThemeController themeController = Get.put(ThemeController());

    AudioPlayer.global.setAudioContext(
      const AudioContext(
        android: AudioContextAndroid(
          audioMode: AndroidAudioMode.ringtone,
          contentType: AndroidContentType.music,
          usageType: AndroidUsageType.alarm,
          audioFocus: AndroidAudioFocus.gainTransient,
        ),
      ),
    );

    SystemChrome.setPreferredOrientations([
      DeviceOrientation.portraitUp,
      DeviceOrientation.portraitDown,
    ]);
    SystemChrome.setSystemUIOverlayStyle(
      const SystemUiOverlayStyle(statusBarColor: Colors.transparent),
    );
  } catch (e, stackTrace) {
    initError = e.toString();
    initStackTrace = stackTrace.toString();
    debugPrint('Initialization error: $e');
    debugPrint('Stack trace: $stackTrace');
  }

  runApp(
    UltimateAlarmClockApp(initError: initError, initStackTrace: initStackTrace),
  );
}


class UltimateAlarmClockApp extends StatelessWidget {
  final String? initError;
  final String? initStackTrace;

  const UltimateAlarmClockApp({
    super.key,
    this.initError,
    this.initStackTrace,
  });

  @override
  Widget build(BuildContext context) {
    if (initError != null) {
      return MaterialApp(
        theme: kLightThemeData,
        darkTheme: kThemeData,
        themeMode: ThemeMode.system,
        home: Scaffold(
          body: Center(
            child: Padding(
              padding: const EdgeInsets.all(24.0),
              child: SingleChildScrollView(
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    const Icon(
                      Icons.error_outline,
                      color: Colors.red,
                      size: 64,
                    ),
                    const SizedBox(height: 16),
                    const Text(
                      'Initialization Error',
                      style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold),
                    ),
                    const SizedBox(height: 16),
                    SelectableText(
                      'Error: $initError\n\nStack trace:\n$initStackTrace',
                      style: const TextStyle(fontFamily: 'monospace'),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      );
    }

    return GetMaterialApp(
      theme: kLightThemeData,
      darkTheme: kThemeData,
      themeMode: ThemeMode.system,
      title: 'UltiClock',
      initialRoute: AppPages.INITIAL,
      getPages: AppPages.routes,
      translations: AppTranslations(),
      locale: loc,
      fallbackLocale: const Locale('en', 'US'),
      builder: (BuildContext context, Widget? error) {
        ErrorWidget.builder = (FlutterErrorDetails? error) {
          return CustomErrorScreen(errorDetails: error!);
        };
        return error!;
      },
    );
  }
}
