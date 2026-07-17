package com.health.openscale.core.bluetooth.lib;

public class StandardImpedanceLib {
    private final boolean isMale;
    private final int age;
    private final double weightKg;
    private final double heightM;
    private final double impedance;

    public StandardImpedanceLib(boolean isMale, int age, double weightKg, double heightM, double impedance) {
        this.isMale = isMale;
        this.age = age;
        this.weightKg = weightKg;
        this.heightM = heightM;
        this.impedance = impedance;
    }

    private double getH2rCoeff() {
        double heightCm = heightM * 100.0;
        return (heightCm * heightCm) / impedance;
    }

    public double getFatFreeMassKg() {
        if (isMale) {
            return -10.68 + 0.65 * getH2rCoeff() + 0.26 * weightKg + 0.02 * impedance;
        } else {
            return -9.53 + 0.69 * getH2rCoeff() + 0.17 * weightKg + 0.02 * impedance;
        }
    }

    public double getTotalFatPercentage() {
        double fatPercent = (1.0 - getFatFreeMassKg() / weightKg) * 100.0;
        if (fatPercent < 3.0) return 3.0;
        if (fatPercent > 70.0) return 70.0;
        return fatPercent;
    }

    public double getTotalBodyWaterPercentage() {
        double liters = isMale ? (1.2 + 0.45 * getH2rCoeff() + 0.18 * weightKg) : (3.75 + 0.45 * getH2rCoeff() + 0.11 * weightKg);
        double waterKg = 0.99513 * liters;
        return (waterKg / weightKg) * 100.0;
    }

    public double getSkeletalMusclePercentage() {
        int genderInt = isMale ? 1 : 0;
        double muscleKg = 0.401 * getH2rCoeff() + 3.825 * genderInt - 0.071 * age + 5.102;
        return (muscleKg / weightKg) * 100.0;
    }

    public double getBoneMassKg() {
        double factor = isMale ? 0.057 : 0.05;
        return factor * getFatFreeMassKg();
    }
}
