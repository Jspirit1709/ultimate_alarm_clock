import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:ultimate_alarm_clock/app/modules/addOrUpdateAlarm/controllers/add_or_update_alarm_controller.dart';

class ExerciseChallengeTile extends StatelessWidget {
  final AddOrUpdateAlarmController controller;

  const ExerciseChallengeTile({super.key, required this.controller});

  @override
  Widget build(BuildContext context) {
    return Obx(
      () => SwitchListTile(
        title: Text('Exercise Challenge'.tr),
        subtitle: Text('exerciseDescription'.tr),
        value: controller.isExerciseChallengeEnabled.value,
        onChanged: (value) {
          controller.isExerciseChallengeEnabled.value = value;
          if (value) {
            _showExerciseSettingsDialog(context);
          }
        },
      ),
    );
  }

  void _showExerciseSettingsDialog(BuildContext context) {
    showDialog(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Exercise Challenge'.tr),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'Select exercise type'.tr,
                style: const TextStyle(fontWeight: FontWeight.bold),
              ),
              const SizedBox(height: 8),
              DropdownButtonFormField<String>(
                value: controller.selectedExercise.value,
                decoration: InputDecoration(
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(8),
                  ),
                ),
                items: const [
                  DropdownMenuItem(value: 'PUSHUP', child: Text('Push-ups')),
                  DropdownMenuItem(value: 'SQUAT', child: Text('Squats')),
                  DropdownMenuItem(value: 'SITUP', child: Text('Sit-ups')),
                  DropdownMenuItem(value: 'LUNGE', child: Text('Lunges')),
                  DropdownMenuItem(value: 'JACK', child: Text('Jumping Jacks')),
                  DropdownMenuItem(value: 'PLANK', child: Text('Plank')),
                ],
                onChanged: (value) {
                  controller.selectedExercise.value = value ?? 'PUSHUP';
                },
              ),
              const SizedBox(height: 16),
              Text(
                'Repetitions'.tr,
                style: const TextStyle(fontWeight: FontWeight.bold),
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  IconButton(
                    onPressed: () {
                      if (controller.exerciseReps.value > 1) {
                        controller.exerciseReps.value--;
                      }
                    },
                    icon: const Icon(Icons.remove),
                  ),
                  Expanded(
                    child: TextField(
                      keyboardType: TextInputType.number,
                      textAlign: TextAlign.center,
                      controller: TextEditingController(
                        text: controller.exerciseReps.value.toString(),
                      ),
                      onChanged: (value) {
                        final reps = int.tryParse(value);
                        if (reps != null && reps > 0) {
                          controller.exerciseReps.value = reps;
                        }
                      },
                      decoration: InputDecoration(
                        border: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(8),
                        ),
                      ),
                    ),
                  ),
                  IconButton(
                    onPressed: () {
                      controller.exerciseReps.value++;
                    },
                    icon: const Icon(Icons.add),
                  ),
                ],
              ),
            ],
          ),
        ),
        actions: [
          TextButton(
            onPressed: () {
              controller.isExerciseChallengeEnabled.value = false;
              Navigator.pop(context);
            },
            child: Text('Cancel'.tr),
          ),
          TextButton(
            onPressed: () {
              Navigator.pop(context);
            },
            child: Text('OK'.tr),
          ),
        ],
      ),
    );
  }
}
