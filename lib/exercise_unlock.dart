import 'package:flutter/services.dart';

/// Service for exercise-based alarm unlock
/// This uses ML Kit pose detection to count exercises (push-ups, squats, etc.)
/// before allowing the alarm to be dismissed.
class ExerciseUnlockService {
  static const MethodChannel _channel = MethodChannel('exercise_unlock');

  /// Start the exercise unlock activity
  /// [reps] - Number of repetitions required (default: 1)
  /// [exercise] - Type of exercise: "PUSHUP", "SQUAT", "SITUP", "LUNGE", "JACK"
  ///
  /// Example:
  /// ```dart
  /// await ExerciseUnlockService.startUnlock(reps: 5, exercise: "PUSHUP");
  /// ```
  static Future<void> startUnlock({
    int reps = 1,
    String exercise = "PUSHUP",
  }) async {
    try {
      await _channel.invokeMethod('startExerciseUnlock', {
        'reps': reps,
        'exercise': exercise,
      });
    } on PlatformException catch (e) {
      print('Failed to start exercise unlock: ${e.message}');
    }
  }
}

/// Exercise types available for unlock
enum ExerciseType {
  pushup('PUSHUP', 'Push-ups'),
  squat('SQUAT', 'Squats'),
  situp('SITUP', 'Sit-ups'),
  lunge('LUNGE', 'Lunges'),
  jack('JACK', 'Jumping Jacks');

  final String code;
  final String label;

  const ExerciseType(this.code, this.label);
}
