package me.elizarov.weather;

import android.car.Car;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Only SUN_TIME is written; the OEM service owns automatic day/night switching. */
final class CarSunTime {
    static final String PERMISSION = "android.car.permission.CAR_VENDOR_EXTENSION";
    static final int PROPERTY = 557871658;

    static void publish(Context context, int value, BooleanSupplier active) throws Exception {
        CompletableFuture<Car> connected = new CompletableFuture<>();
        Car car = Car.createCar(context, null, 0, (readyCar, ready) -> {
            if (ready) connected.complete(readyCar);
        });
        if (car == null) throw new IllegalStateException("CarService unavailable");
        try {
            Car ready = connected.get(3, TimeUnit.SECONDS);
            CarPropertyManager manager = (CarPropertyManager) ready.getCarManager(Car.PROPERTY_SERVICE);
            if (manager == null) throw new IllegalStateException("Car property service unavailable");
            if (!active.getAsBoolean()) throw new InterruptedException("Solar update cancelled");
            CarPropertyValue<Integer> current = manager.getProperty(Integer.class, PROPERTY, 0);
            if (current == null || current.getStatus() != CarPropertyValue.STATUS_AVAILABLE
                    || current.getValue() != value) {
                manager.setProperty(Integer.class, PROPERTY, 0, value);
            }
            CarPropertyValue<Integer> confirmed = manager.getProperty(Integer.class, PROPERTY, 0);
            if (confirmed == null || confirmed.getStatus() != CarPropertyValue.STATUS_AVAILABLE
                    || confirmed.getValue() != value)
                throw new IllegalStateException("SUN_TIME readback mismatch");
        } finally {
            car.disconnect();
        }
    }
}
