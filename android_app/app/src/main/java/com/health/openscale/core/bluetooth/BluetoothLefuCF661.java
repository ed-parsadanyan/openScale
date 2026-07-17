package com.health.openscale.core.bluetooth;

import android.content.Context;

import com.health.openscale.R;
import com.health.openscale.core.OpenScale;
import com.health.openscale.core.datatypes.ScaleMeasurement;
import com.health.openscale.core.datatypes.ScaleUser;
import com.health.openscale.core.utils.Converters;

import java.util.UUID;

public class BluetoothLefuCF661 extends BluetoothCommunication {
    
    private final UUID WEIGHT_MEASUREMENT_SERVICE = BluetoothGattUuid.fromShortCode(0xfff0);
    private final UUID WEIGHT_MEASUREMENT_CHARACTERISTIC = BluetoothGattUuid.fromShortCode(0xfff1);
    private final UUID WEIGHT_CUSTOM0_CHARACTERISTIC = BluetoothGattUuid.fromShortCode(0xfff3);

// --- DRIVER STATE VARIABLES ---
    private boolean isMeasurementSaved = false;
    private float impTorso = 0f, impRA = 0f, impLA = 0f, impRL = 0f, impLL = 0f;

    public BluetoothLefuCF661(Context context) {
        super(context);
    }

    @Override
    public String driverName() {
        return "Lefu CF661 (8-Electrode)";
    }

    @Override
    protected boolean onNextStep(int stepNr) {
        switch (stepNr) {
            case 0:
                ScaleUser selectedUser = OpenScale.getInstance().getSelectedScaleUser();
                byte userId = (byte) 0x01;
                byte sex = selectedUser.getGender().isMale() ? (byte) 0x01 : (byte) 0x00;
                byte exerciseLevel = (byte) 0x01;
                byte height = (byte) selectedUser.getBodyHeight();
                byte age = (byte) selectedUser.getAge();
                byte unit = 0x01; // kg

                byte[] configBytes = {(byte) 0xfe, userId, sex, exerciseLevel, height, age, unit, (byte) 0x00};
                configBytes[configBytes.length - 1] = xorChecksum(configBytes, 1, configBytes.length - 2);

                writeBytes(WEIGHT_MEASUREMENT_SERVICE, WEIGHT_MEASUREMENT_CHARACTERISTIC, configBytes);
                break;
            case 1:
                setNotificationOn(WEIGHT_MEASUREMENT_SERVICE, WEIGHT_MEASUREMENT_CHARACTERISTIC);
                setNotificationOn(WEIGHT_MEASUREMENT_SERVICE, WEIGHT_CUSTOM0_CHARACTERISTIC);
                break;
            case 2:
                sendMessage(R.string.info_step_on_scale, 0);
                break;
            default:
                return false;
        }
        return true;
    }

    @Override
    public void onBluetoothNotify(UUID characteristic, byte[] value) {
        final byte[] data = value;

        if (data != null && data.length >= 6) {
            
            // 1. Parse 50kHz impedance for all 5 segments (RA, LA, Torso, RL, LL)
            if (data[0] == 0x03 && data[1] == 0x0C && data.length >= 14) {
                if (data[3] == 0x01) { 
                    impRA = (((data[5] & 0xFF) << 8) | (data[4] & 0xFF)) / 10.0f;
                    impLA = (((data[7] & 0xFF) << 8) | (data[6] & 0xFF)) / 10.0f;
                    impTorso = (((data[9] & 0xFF) << 8) | (data[8] & 0xFF)) / 10.0f;
                    impRL = (((data[11] & 0xFF) << 8) | (data[10] & 0xFF)) / 10.0f;
                    impLL = (((data[13] & 0xFF) << 8) | (data[12] & 0xFF)) / 10.0f;
                }
            }

            // 2. Parse weight, status, and heart rate
            if (data[0] == 0x01 && data[1] == 0x0D) {
                
                if (data[2] == 0x01) {
                    isMeasurementSaved = false; 
                }
                // Wait for the 0xA5 packet (final status with heart rate)
                else if (data[2] == (byte)0xA5) {
                    if (!isMeasurementSaved) {
                        isMeasurementSaved = true;
                        
                        // Extract heart rate
                        int heartRate = data[7] & 0xFF;
                        
                        // Extract weight
                        int weightRaw = ((data[5] & 0xFF) << 8) | (data[4] & 0xFF);
                        float weight = weightRaw / 100.0f;
                        
                        ScaleMeasurement scaleBtData = new ScaleMeasurement();
                        ScaleUser user = OpenScale.getInstance().getSelectedScaleUser();
                        scaleBtData.setWeight(Converters.toKilogram(weight, user.getScaleUnit()));
                        
                        // --- Store username and heart rate in the measurement comment ---
                        String customComment = user.getUserName();
                        if (heartRate > 0 && heartRate < 255) {
                            customComment += " | HR: " + heartRate + " bpm";
                        }
                        scaleBtData.setComment(customComment);
                        
                        // --- Calculate hand-to-foot impedance ---
                        float rightSideImp = impRA + impTorso + impRL;
                        float leftSideImp = impLA + impTorso + impLL;
                        float totalImp = (rightSideImp + leftSideImp) / 2.0f;
                        
                        if (totalImp > 0) {
                            
                            // 1. Scientific library (for real physiological parameters)
                            com.health.openscale.core.bluetooth.lib.StandardImpedanceLib sciLib = 
                                new com.health.openscale.core.bluetooth.lib.StandardImpedanceLib(
                                    user.getGender().isMale(), user.getAge(), weight, user.getBodyHeight() / 100.0, totalImp
                                );
                                
                            // 2. Xiaomi library (used for visceral fat estimation)
                            int sex = user.getGender().isMale() ? 1 : 0;
                            com.health.openscale.core.bluetooth.lib.MiScaleLib miLib = 
                                new com.health.openscale.core.bluetooth.lib.MiScaleLib(sex, user.getAge(), user.getBodyHeight());
                            
                            // Populate scale measurement data
                            scaleBtData.setFat((float) sciLib.getTotalFatPercentage());
                            scaleBtData.setWater((float) sciLib.getTotalBodyWaterPercentage());
                            scaleBtData.setMuscle((float) sciLib.getSkeletalMusclePercentage());
                            scaleBtData.setBone((float) sciLib.getBoneMassKg());
                            scaleBtData.setLbm((float) sciLib.getFatFreeMassKg());
                            
                            // Set visceral fat from Xiaomi's formula
                            scaleBtData.setVisceralFat(miLib.getVisceralFat(weight));
                        }
                        
                        addScaleMeasurement(scaleBtData);
                    }
                }
            }
        }
    }
}
