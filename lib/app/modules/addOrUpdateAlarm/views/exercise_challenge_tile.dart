import 'package:flutter/material.dart';
import 'package:get/get.dart';
import 'package:permission_handler/permission_handler.dart';
import 'package:ultimate_alarm_clock/app/modules/addOrUpdateAlarm/controllers/add_or_update_alarm_controller.dart';
import 'package:ultimate_alarm_clock/app/utils/constants.dart';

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
        onChanged: (value) async {
          if (value) {
            // Pedir permiso de cámara antes de activar el reto
            final status = await Permission.camera.request();
            if (status.isGranted) {
              controller.isExerciseChallengeEnabled.value = value;
              _showExerciseSettingsDialog(context);
            } else {
              // Dejar desactivado y mostrar aviso
              controller.isExerciseChallengeEnabled.value = false;
              Get.snackbar(
                'Permiso de cámara necesario',
                'El reto de ejercicio requiere acceso a la cámara.',
                snackPosition: SnackPosition.BOTTOM,
                duration: const Duration(seconds: 5),
              );
            }
          } else {
            controller.isExerciseChallengeEnabled.value = value;
          }
        },
      ),
    );
  }

  void _showExerciseSettingsDialog(BuildContext context) {
    final theme = controller.themeController;
    const exercises = {
      'PUSHUP': 'Flexiones',
      'SQUAT': 'Sentadillas',
      'SITUP': 'Abdominales',
      'LUNGE': 'Zancadas',
      'JACK': 'Saltos de tijera',
      'PLANK': 'Plancha',
    };

    // Mismo estilo de diálogo que los demás desafíos
    Get.defaultDialog(
      titlePadding: const EdgeInsets.symmetric(vertical: 20),
      backgroundColor: theme.secondaryBackgroundColor.value,
      title: 'Exercise Challenge'.tr,
      titleStyle: Theme.of(context).textTheme.displaySmall,
      barrierDismissible: false,
      content: Obx(() {
        final textColor = theme.primaryTextColor.value;
        return Column(
          children: [
            DropdownButton<String>(
              value: controller.selectedExercise.value,
              dropdownColor: theme.secondaryBackgroundColor.value,
              style: Theme.of(context)
                  .textTheme
                  .bodyLarge!
                  .copyWith(color: textColor),
              items: [
                for (final e in exercises.entries)
                  DropdownMenuItem(value: e.key, child: Text(e.value)),
              ],
              onChanged: (value) =>
                  controller.selectedExercise.value = value ?? 'PUSHUP',
            ),
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 10),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  IconButton(
                    color: textColor,
                    icon: const Icon(Icons.remove),
                    onPressed: () {
                      if (controller.exerciseReps.value > 1) {
                        controller.exerciseReps.value--;
                      }
                    },
                  ),
                  Text(
                    '${controller.exerciseReps.value}',
                    style: Theme.of(context)
                        .textTheme
                        .displayMedium!
                        .copyWith(color: textColor),
                  ),
                  IconButton(
                    color: textColor,
                    icon: const Icon(Icons.add),
                    onPressed: () => controller.exerciseReps.value++,
                  ),
                ],
              ),
            ),
            Text(
              controller.selectedExercise.value == 'PLANK'
                  ? 'Segundos / repeticiones'
                  : 'Repetitions'.tr,
              style: Theme.of(context).textTheme.bodyMedium,
            ),
            const SizedBox(height: 10),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceEvenly,
              children: [
                TextButton(
                  onPressed: () {
                    controller.isExerciseChallengeEnabled.value = false;
                    Get.back();
                  },
                  child: Text('Cancel'.tr, style: TextStyle(color: textColor)),
                ),
                TextButton(
                  style: TextButton.styleFrom(backgroundColor: kprimaryColor),
                  onPressed: () => Get.back(),
                  child: const Text('OK', style: TextStyle(color: Colors.black)),
                ),
              ],
            ),
          ],
        );
      }),
    );
  }
}
