# Exercise Unlock Feature for Ultimate Alarm Clock

## Overview
This feature adds exercise-based alarm dismissal similar to Alarmy. Users must complete physical exercises (push-ups, squats, etc.) detected via camera using ML Kit pose detection before the alarm can be dismissed.

## Features
- **6 Exercise Types**: Push-ups, Squats, Sit-ups, Lunges, Jumping Jacks, Planks
- **Pose Detection**: Uses Google ML Kit Pose Detection for accurate counting
- **Form Validation**: Only counts valid repetitions with proper form
- **Visual Feedback**: Real-time skeleton overlay showing pose and progress
- **Emergency Exit**: Hold button for 15 seconds to bypass (in case of camera failure)
- **Anti-Cheat**: Cannot close activity until exercise is completed
- **Lock Screen Support**: Works even when phone is locked/screen is off

## Implementation Details

### Android Native Code
- **ExerciseCounter.kt**: Core exercise counting logic with pose validation
- **PoseOverlayView.kt**: Visual skeleton overlay on camera feed
- **ExerciseUnlockActivity.kt**: Activity that blocks until exercise is completed
- **Layout**: `activity_exercise_unlock.xml`

### Flutter Integration
- **exercise_unlock.dart**: Flutter service to invoke native unlock activity
- **Method Channel**: `exercise_unlock` channel for Flutter-Native communication

## Usage in Flutter

```dart
import 'exercise_unlock.dart';

// Start exercise unlock with 5 push-ups
await ExerciseUnlockService.startUnlock(
  reps: 5,
  exercise: ExerciseType.pushup.code,
);

// Or with different exercise
await ExerciseUnlockService.startUnlock(
  reps: 10,
  exercise: ExerciseType.squat.code,
);
```

## Available Exercises

| Exercise Type | Code | Description |
|--------------|------|-------------|
| Push-ups | PUSHUP | Classic push-ups |
| Squats | SQUAT | Bodyweight squats |
| Sit-ups | SITUP | Abdominal sit-ups |
| Lunges | LUNGE | Forward lunges |
| Jumping Jacks | JACK | Jumping jacks |
| Plank | PLANK | Plank hold (timer mode) |

## Exercise Validation

Each exercise validates specific form parameters:

- **Push-ups**: Elbow angle (150° up, 100° down), body horizontal
- **Squats**: Knee angle (160° up, 100° down)
- **Sit-ups**: Torso angle (150° up, 105° down)
- **Lunges**: Knee angle (165° up, 100° down), foot spread
- **Jumping Jacks**: Foot spread ratio (1.1x to 1.7x shoulder width)
- **Plank**: Torso angle <45°, knee angle >155° (timer mode)

## Permissions Required

The following permissions are already included in AndroidManifest.xml:
- `CAMERA` - For pose detection
- `SYSTEM_ALERT_WINDOW` - For overlay on lock screen
- `DISABLE_KEYGUARD` - To dismiss lock screen
- `WAKE_LOCK` - To keep screen on

## Dependencies Added to build.gradle

```gradle
// Camera for exercise detection
implementation 'androidx.camera:camera-core:1.3.4'
implementation 'androidx.camera:camera-camera2:1.3.4'
implementation 'androidx.camera:camera-lifecycle:1.3.4'
implementation 'androidx.camera:camera-view:1.3.4'

// ML Kit Pose Detection
implementation 'com.google.mlkit:pose-detection-accurate:18.0.0-beta5'
```

## Integration with Alarm Flow

1. When alarm triggers, play alarm sound
2. Show "Dismiss with Exercise" option
3. User selects exercise type and repetition count
4. Call `ExerciseUnlockService.startUnlock()`
5. Native Activity opens with camera
6. User performs exercise while camera counts reps
7. When target reached, broadcast sent to Flutter
8. Flutter stops alarm and dismisses notification

## Notes

- Front camera is used by default (better for self-view)
- Minimum rep time: 600ms between repetitions
- Pose detection requires good lighting
- User's face and full body should be visible
- Emergency exit available for camera failures

## Future Enhancements

- Save user's preferred exercise and rep count per alarm
- Difficulty levels (stricter form validation)
- Sound feedback on each rep
- Progress bar animations
- History of exercises completed
