package com.synoraide.app.ui.viewmodel

object BoardDefinitions {
    val ALL_BOARDS = listOf(
        // === ARDUINO ===
        ArduinoBoard(
            name = "Arduino Uno R3",
            fqbn = "arduino:avr:uno",
            category = "Arduino",
            description = "Classic ATmega328P development board, ideal for learning and prototyping.",
            version = "1.8.0",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "Arduino Nano",
            fqbn = "arduino:avr:nano",
            category = "Arduino",
            description = "Compact ATmega328P board, breadboard-friendly and highly popular.",
            version = "1.8.0",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "Arduino Mega 2560",
            fqbn = "arduino:avr:mega",
            category = "Arduino",
            description = "ATmega2560 board with 54 digital pins, 16 analog pins, and larger memory.",
            version = "1.8.0",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "Arduino Leonardo",
            fqbn = "arduino:avr:leonardo",
            category = "Arduino",
            description = "ATmega32U4 board with built-in USB communication, behaves as mouse/keyboard.",
            version = "1.8.6",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "Arduino Micro",
            fqbn = "arduino:avr:micro",
            category = "Arduino",
            description = "Small form-factor ATmega32U4 board, breadboard-ready with micro USB.",
            version = "1.8.6",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "Arduino Uno R4 Minima",
            fqbn = "arduino:renesas_uno:minima",
            category = "Arduino",
            description = "32-bit Renesas RA4M1 ARM Cortex-M4 microcontroller running at 48 MHz.",
            version = "1.0.1",
            latestVersion = "1.1.2"
        ),
        ArduinoBoard(
            name = "Arduino Uno R4 WiFi",
            fqbn = "arduino:renesas_uno:wifi",
            category = "Arduino",
            description = "32-bit Renesas Uno with ESP32-S3 co-processor for full Wi-Fi/Bluetooth connectivity.",
            version = "1.0.1",
            latestVersion = "1.1.2"
        ),
        ArduinoBoard(
            name = "Arduino GIGA R1 WiFi",
            fqbn = "arduino:mbed_giga:giga",
            category = "Arduino",
            description = "Dual-core STM32H7 board with full Wi-Fi, BLE, and abundant connectivity.",
            version = "1.0.0",
            latestVersion = "1.0.5"
        ),
        ArduinoBoard(
            name = "Arduino Nano Every",
            fqbn = "arduino:megaavr:nanoevery",
            category = "Arduino",
            description = "Robust, cost-effective replacement for the classic Nano, built on ATmega4809.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino Nano 33 IoT",
            fqbn = "arduino:samd:nano_33_iot",
            category = "Arduino",
            description = "SAMD21 board with ESP32-based WiFi/BLE module and secure crypto chip.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino Nano 33 BLE",
            fqbn = "arduino:mbed_nano:nano33ble",
            category = "Arduino",
            description = "NINA-B306 based BLE board with powerful 9-axis inertial measurement unit (IMU).",
            version = "2.1.0",
            latestVersion = "2.1.0"
        ),
        ArduinoBoard(
            name = "Arduino Nano RP2040 Connect",
            fqbn = "arduino:mbed_nano:nanorp2040connect",
            category = "Arduino",
            description = "Raspberry Pi RP2040 based Nano with built-in Wi-Fi, BLE, IMU, and microphone.",
            version = "2.1.0",
            latestVersion = "2.2.0"
        ),
        ArduinoBoard(
            name = "Arduino Nano ESP32",
            fqbn = "arduino:esp32:nanoesp32",
            category = "Arduino",
            description = "NORA-W106 based board with full ESP32-S3, supports Arduino and MicroPython.",
            version = "2.0.13",
            latestVersion = "2.0.13"
        ),
        ArduinoBoard(
            name = "Arduino Due",
            fqbn = "arduino:sam:arduino_due_x",
            category = "Arduino",
            description = "32-bit ARM Cortex-M3 (SAM3X8E) board with 84 MHz and 54 digital I/O lines.",
            version = "1.6.12",
            latestVersion = "1.6.12"
        ),
        ArduinoBoard(
            name = "Arduino Zero",
            fqbn = "arduino:samd:arduino_zero_edbg",
            category = "Arduino",
            description = "32-bit SAMD21 board with integrated hardware debugger (EDBG).",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino MKR WiFi 1010",
            fqbn = "arduino:samd:mkrwifi1010",
            category = "Arduino",
            description = "SAMD21 based IoT module with secure Wi-Fi, BLE, and rechargeable battery support.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino MKR Zero",
            fqbn = "arduino:samd:mkrzero",
            category = "Arduino",
            description = "SAMD21 board with built-in SD card connector for reading/writing file logs.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino MKR WAN 1310",
            fqbn = "arduino:samd:mkrwan1310",
            category = "Arduino",
            description = "LoRa connectivity development board with ultra-low power consumption.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino MKR GSM 1400",
            fqbn = "arduino:samd:mkrgsm1400",
            category = "Arduino",
            description = "Cellular GSM/GPRS IoT board ideal for remote sensor logging.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino MKR FOX 1200",
            fqbn = "arduino:samd:mkrfox1200",
            category = "Arduino",
            description = "Sigfox LPWAN board for low power, long-range European wireless IoT applications.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino MKR NB 1500",
            fqbn = "arduino:samd:mkrnb1500",
            category = "Arduino",
            description = "NarrowBand NB-IoT and LTE-M board for ultra-low power cell telemetry.",
            version = "1.8.13",
            latestVersion = "1.8.13"
        ),
        ArduinoBoard(
            name = "Arduino Portenta H7",
            fqbn = "arduino:mbed_portenta:envie_m7",
            category = "Arduino",
            description = "Dual-core STM32H7 industrial microcontroller capable of high-level task automation.",
            version = "4.0.2",
            latestVersion = "4.1.0"
        ),
        ArduinoBoard(
            name = "Arduino Portenta X8",
            fqbn = "arduino:mbed_portenta:envie_x8",
            category = "Arduino",
            description = "SOM featuring NXP i.MX 8M Mini Linux together with STM32H7 processor.",
            version = "4.0.2",
            latestVersion = "4.1.0"
        ),
        ArduinoBoard(
            name = "Arduino Nicla Sense ME",
            fqbn = "arduino:mbed_nicla:nicla_sense",
            category = "Arduino",
            description = "Tiny sensor intelligence board featuring Bosch Sensortec environmental & motion sensors.",
            version = "2.1.0",
            latestVersion = "2.1.0"
        ),
        ArduinoBoard(
            name = "Arduino Nicla Vision",
            fqbn = "arduino:mbed_nicla:nicla_vision",
            category = "Arduino",
            description = "Small intelligence vision node with color camera, microphone, and distance sensors.",
            version = "2.1.0",
            latestVersion = "2.1.0"
        ),
        ArduinoBoard(
            name = "Arduino Pro Micro",
            fqbn = "arduino:avr:promicro",
            category = "Arduino",
            description = "Small ATmega32U4 board resembling the Pro Mini, with built-in micro USB.",
            version = "1.8.6",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "Arduino Pro Mini",
            fqbn = "arduino:avr:promini",
            category = "Arduino",
            description = "Ultra-small, barebones ATmega328P board with no on-board USB circuitry.",
            version = "1.8.6",
            latestVersion = "1.8.6"
        ),

        // === ESP8266 ===
        ArduinoBoard(
            name = "NodeMCU 1.0 (ESP-12E)",
            fqbn = "esp8266:esp8266:nodemcuv2",
            category = "ESP8266",
            description = "Most common ESP8266 development board with built-in Wi-Fi and CP2102 USB converter.",
            version = "3.1.1",
            latestVersion = "3.1.2"
        ),
        ArduinoBoard(
            name = "NodeMCU 0.9 (ESP-12)",
            fqbn = "esp8266:esp8266:nodemcu",
            category = "ESP8266",
            description = "Early ESP8266 board variation with slightly wider breadboard footprint.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "Wemos D1 Mini",
            fqbn = "esp8266:esp8266:d1_mini",
            category = "ESP8266",
            description = "Highly compact ESP8266 board, widely used for IoT home automation shields.",
            version = "3.1.1",
            latestVersion = "3.1.2"
        ),
        ArduinoBoard(
            name = "Wemos D1 Mini Pro",
            fqbn = "esp8266:esp8266:d1_mini_pro",
            category = "ESP8266",
            description = "D1 Mini upgrade with 16MB flash, CP2104, and external antenna connector.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "Wemos D1 R1",
            fqbn = "esp8266:esp8266:d1",
            category = "ESP8266",
            description = "Arduino Uno form-factor board equipped with an ESP-12E Wi-Fi module.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "ESP-01 (Generic ESP8266)",
            fqbn = "esp8266:esp8266:generic",
            category = "ESP8266",
            description = "Tiny 8-pin ESP8266 module, widely used as serial Wi-Fi adapters for Arduino.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "ESP-12E Module",
            fqbn = "esp8266:esp8266:esp12e",
            category = "ESP8266",
            description = "Standard FCC certified bare ESP8266 module with PCB trace antenna.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "ESP-12F Module",
            fqbn = "esp8266:esp8266:esp12f",
            category = "ESP8266",
            description = "Optimized ESP-12E module with improved antenna layout and impedance matching.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "Adafruit Feather HUZZAH ESP8266",
            fqbn = "esp8266:esp8266:huzzah",
            category = "ESP8266",
            description = "All-in-one ESP8266 board with built-in USB serial and battery charger.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),
        ArduinoBoard(
            name = "SparkFun ESP8266 Thing",
            fqbn = "esp8266:esp8266:thing",
            category = "ESP8266",
            description = "ESP8266 breakout board designed with LiPo charging circuitry.",
            version = "3.1.1",
            latestVersion = "3.1.1"
        ),

        // === ESP32 / ESPRESSIF ===
        ArduinoBoard(
            name = "ESP32 Dev Module",
            fqbn = "esp32:esp32:esp32",
            category = "ESP32 / Espressif",
            description = "Standard ESP32-WROOM-32 breakout board featuring dual-core CPU, Wi-Fi, and BLE.",
            version = "2.0.11",
            latestVersion = "2.0.14"
        ),
        ArduinoBoard(
            name = "NodeMCU-32S",
            fqbn = "esp32:esp32:nodemcu-32s",
            category = "ESP32 / Espressif",
            description = "An Amica-designed NodeMCU platform variation utilizing the ESP-WROOM-32 module.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "ESP32-WROOM-32D",
            fqbn = "esp32:esp32:wroom32d",
            category = "ESP32 / Espressif",
            description = "Classic WROOM module containing Espressif's high-performance dual-core chip.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "ESP32-S2 Dev Kit",
            fqbn = "esp32:esp32:esp32s2",
            category = "ESP32 / Espressif",
            description = "Single-core ESP32-S2 module with hardware security engine and native USB capabilities.",
            version = "2.0.11",
            latestVersion = "2.0.14"
        ),
        ArduinoBoard(
            name = "ESP32-S3 Dev Kit",
            fqbn = "esp32:esp32:esp32s3",
            category = "ESP32 / Espressif",
            description = "Dual-core ESP32-S3 equipped with vector instructions for machine learning/voice processing.",
            version = "2.0.11",
            latestVersion = "2.0.14"
        ),
        ArduinoBoard(
            name = "ESP32-C3 Dev Kit",
            fqbn = "esp32:esp32:esp32c3",
            category = "ESP32 / Espressif",
            description = "Cost-effective, single-core RISC-V microcontroller with integrated Wi-Fi and Bluetooth 5 (LE).",
            version = "2.0.11",
            latestVersion = "2.0.14"
        ),
        ArduinoBoard(
            name = "ESP32-C2 Dev Kit (ESP8684)",
            fqbn = "esp32:esp32:esp32c2",
            category = "ESP32 / Espressif",
            description = "Ultra-low-cost, single-core RISC-V chip (ESP8684) with 2.4 GHz Wi-Fi and Bluetooth 5 (LE) — a smaller, cheaper sibling of the C3.",
            version = "2.0.11",
            latestVersion = "2.0.14"
        ),
        ArduinoBoard(
            name = "ESP32-CAM",
            fqbn = "esp32:esp32:esp32cam",
            category = "ESP32 / Espressif",
            description = "Highly competitive small camera module featuring OV2640 camera lens and MicroSD card slot.",
            version = "2.0.11",
            latestVersion = "2.0.14"
        ),
        ArduinoBoard(
            name = "Adafruit Feather ESP32",
            fqbn = "esp32:esp32:featheresp32",
            category = "ESP32 / Espressif",
            description = "Adafruit feather format ESP32 board, excellent for portable battery power.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "TinyPICO",
            fqbn = "esp32:esp32:tinypico",
            category = "ESP32 / Espressif",
            description = "Ultra-small ESP32 board with 4MB extra pSRAM, RGB LED, and high efficiency power path.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "FireBeetle ESP32",
            fqbn = "esp32:esp32:firebeetle32",
            category = "ESP32 / Espressif",
            description = "Low power consumption board designed by DFRobot, consuming only 10uA in sleep mode.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "M5Stack Core",
            fqbn = "esp32:esp32:m5stack-core",
            category = "ESP32 / Espressif",
            description = "Modular enclosed ESP32 core featuring colorful 320x240 LCD screen, buttons, and speaker.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "M5Stack Core2",
            fqbn = "esp32:esp32:m5stack-core2",
            category = "ESP32 / Espressif",
            description = "Enclosed ESP32 with upgraded capacitive touchscreen, vibration motor, and RTC.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "M5StickC",
            fqbn = "esp32:esp32:m5stick-c",
            category = "ESP32 / Espressif",
            description = "Miniature finger-sized ESP32 module containing 0.96-inch screen, IMU, and red LED.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "M5StickC Plus",
            fqbn = "esp32:esp32:m5stick-c-plus",
            category = "ESP32 / Espressif",
            description = "Upgraded M5StickC with larger 1.14-inch screen and larger built-in buzzer.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "Wemos LOLIN32",
            fqbn = "esp32:esp32:lolin32",
            category = "ESP32 / Espressif",
            description = "Classic ESP32-WROOM-32 core board designed by Wemos, featuring LiPo port.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "LOLIN S2 Mini",
            fqbn = "esp32:esp32:lolin_s2_mini",
            category = "ESP32 / Espressif",
            description = "Compact ESP32-S2 board with 4MB flash and 2MB PSRAM, native USB-C.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "LOLIN S3 Mini",
            fqbn = "esp32:esp32:lolin_s3",
            category = "ESP32 / Espressif",
            description = "Small dual-core ESP32-S3 module with 8MB flash and 8MB PSRAM, BLE 5.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "LOLIN C3 Mini",
            fqbn = "esp32:esp32:lolin_c3_mini",
            category = "ESP32 / Espressif",
            description = "Compact RISC-V single-core ESP32-C3 board with USB-C and RGB WS2812 LED.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "WT32-SC01",
            fqbn = "esp32:esp32:wt32-sc01",
            category = "ESP32 / Espressif",
            description = "ESP32 board integrated with a gorgeous 3.5-inch color capacitive multi-touch panel.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),

        // === STM32 ===
        ArduinoBoard(
            name = "STM32 Blue Pill (STM32F103C8)",
            fqbn = "STMicroelectronics:stm32:bluepill_f103c8",
            category = "STM32",
            description = "Highly affordable, classic STM32 32-bit Cortex-M3 ARM development board.",
            version = "2.5.0",
            latestVersion = "2.7.1"
        ),
        ArduinoBoard(
            name = "STM32 Black Pill (STM32F411CE)",
            fqbn = "STMicroelectronics:stm32:blackpill_f411ce",
            category = "STM32",
            description = "Powerful ARM Cortex-M4 running at 100 MHz, featuring 512KB flash and 128KB RAM.",
            version = "2.5.0",
            latestVersion = "2.7.1"
        ),
        ArduinoBoard(
            name = "STM32 Black Pill (STM32F401CC)",
            fqbn = "STMicroelectronics:stm32:blackpill_f401cc",
            category = "STM32",
            description = "ARM Cortex-M4 running at 84 MHz with 256KB flash and 64KB RAM.",
            version = "2.5.0",
            latestVersion = "2.5.0"
        ),
        ArduinoBoard(
            name = "Nucleo-F401RE",
            fqbn = "STMicroelectronics:stm32:nucleo_f401re",
            category = "STM32",
            description = "STMicroelectronics Nucleo development board with Arduino headers and ST-Link debugger.",
            version = "2.5.0",
            latestVersion = "2.7.1"
        ),
        ArduinoBoard(
            name = "Nucleo-F411RE",
            fqbn = "STMicroelectronics:stm32:nucleo_f411re",
            category = "STM32",
            description = "Nucleo-64 board utilizing the STM32F411RE MCU for rapid prototype construction.",
            version = "2.5.0",
            latestVersion = "2.7.1"
        ),
        ArduinoBoard(
            name = "Nucleo-F767ZI",
            fqbn = "STMicroelectronics:stm32:nucleo_f767zi",
            category = "STM32",
            description = "High performance Nucleo-144 board with Ethernet connection and plentiful PIN expansions.",
            version = "2.5.0",
            latestVersion = "2.7.1"
        ),
        ArduinoBoard(
            name = "Nucleo-H743ZI",
            fqbn = "STMicroelectronics:stm32:nucleo_h743zi",
            category = "STM32",
            description = "Dual-core ARM Cortex Nucleo board running at 480 MHz, designed for industrial IoT setups.",
            version = "2.5.0",
            latestVersion = "2.7.1"
        ),
        ArduinoBoard(
            name = "Nucleo-G071RB",
            fqbn = "STMicroelectronics:stm32:nucleo_g071rb",
            category = "STM32",
            description = "ST Nucleo-64 based on the energy-efficient STM32G071RB ARM Cortex-M0+ chip.",
            version = "2.5.0",
            latestVersion = "2.5.0"
        ),
        ArduinoBoard(
            name = "Nucleo-L476RG",
            fqbn = "STMicroelectronics:stm32:nucleo_l476rg",
            category = "STM32",
            description = "Ultra-low-power ARM Cortex-M4 Nucleo board ideal for long life battery sensors.",
            version = "2.5.0",
            latestVersion = "2.5.0"
        ),
        ArduinoBoard(
            name = "STM32 Discovery F407",
            fqbn = "STMicroelectronics:stm32:discovery_f407",
            category = "STM32",
            description = "Classic discovery board with accelerometer, microphone, audio DAC, and LEDs.",
            version = "2.5.0",
            latestVersion = "2.5.0"
        ),
        ArduinoBoard(
            name = "STM32F103VET6 Board",
            fqbn = "STMicroelectronics:stm32:f103vet6",
            category = "STM32",
            description = "Generic STM32F103VET6 board with large PIN expansion and abundant hardware peripherals.",
            version = "2.5.0",
            latestVersion = "2.5.0"
        ),
        ArduinoBoard(
            name = "STM32F103ZET6 Board",
            fqbn = "STMicroelectronics:stm32:f103zet6",
            category = "STM32",
            description = "High density STM32F103ZET6 core board containing external FSMC memory buses.",
            version = "2.5.0",
            latestVersion = "2.5.0"
        ),

        // === RASPBERRY PI ===
        ArduinoBoard(
            name = "Raspberry Pi Pico",
            fqbn = "rp2040:rp2040:pico",
            category = "Raspberry Pi",
            description = "RP2040 dual-core ARM Cortex-M0+ running at 133 MHz, featuring 2MB external flash.",
            version = "3.2.0",
            latestVersion = "3.9.5"
        ),
        ArduinoBoard(
            name = "Raspberry Pi Pico W",
            fqbn = "rp2040:rp2040:picow",
            category = "Raspberry Pi",
            description = "RP2040 with CYW43439 wireless chip for reliable 2.4GHz Wi-Fi and Bluetooth.",
            version = "3.2.0",
            latestVersion = "3.9.5"
        ),
        ArduinoBoard(
            name = "Raspberry Pi Pico 2",
            fqbn = "rp2040:rp2040:pico2",
            category = "Raspberry Pi",
            description = "Featuring Raspberry Pi's custom RP2350 processor with higher clocks and secure boot.",
            version = "1.0.0",
            latestVersion = "1.0.2"
        ),
        ArduinoBoard(
            name = "Waveshare RP2040-Zero",
            fqbn = "rp2040:rp2040:wave_zero",
            category = "Raspberry Pi",
            description = "Miniature postage-stamp sized RP2040 board with USB-C and RGB LED.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),
        ArduinoBoard(
            name = "Waveshare RP2040-Tiny",
            fqbn = "rp2040:rp2040:wave_tiny",
            category = "Raspberry Pi",
            description = "Super-small RP2040 board with a detached USB-C port adapter board for tight enclosures.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),
        ArduinoBoard(
            name = "Adafruit Feather RP2040",
            fqbn = "rp2040:rp2040:feather_rp2040",
            category = "Raspberry Pi",
            description = "Adafruit's Feather form factor RP2040 with NeoPixel and LiPo charging.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),
        ArduinoBoard(
            name = "Adafruit QT Py RP2040",
            fqbn = "rp2040:rp2040:qtpy_rp2040",
            category = "Raspberry Pi",
            description = "Tiny QT Py board with STEMMA QT connector and Neopixel, ideal for miniature modules.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),
        ArduinoBoard(
            name = "SparkFun Pro Micro RP2040",
            fqbn = "rp2040:rp2040:promicro_rp2040",
            category = "Raspberry Pi",
            description = "Breakout featuring WS2812B addressable LED, boot button, and USB-C.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),
        ArduinoBoard(
            name = "Seeed Studio XIAO RP2040",
            fqbn = "rp2040:rp2040:xiao_rp2040",
            category = "Raspberry Pi",
            description = "Thumb-sized RP2040 board with rich interface expansion, great for wearables.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),
        ArduinoBoard(
            name = "Cytron Maker Pi RP2040",
            fqbn = "rp2040:rp2040:makerpi_rp2040",
            category = "Raspberry Pi",
            description = "Beginner-friendly RP2040 board with 7 Grove ports, buzzer, motor drivers, and LEDs.",
            version = "3.2.0",
            latestVersion = "3.2.0"
        ),

        // === TEENSY ===
        ArduinoBoard(
            name = "Teensy 4.0",
            fqbn = "teensy:avr:teensy40",
            category = "Teensy",
            description = "NXP i.MXRT1062 ARM Cortex-M7 running at 600 MHz, the fastest board on the market.",
            version = "1.58.0",
            latestVersion = "1.59.0"
        ),
        ArduinoBoard(
            name = "Teensy 4.1",
            fqbn = "teensy:avr:teensy41",
            category = "Teensy",
            description = "Upgraded Teensy 4.0 with Ethernet, USB host, SD card, and larger physical pin footprint.",
            version = "1.58.0",
            latestVersion = "1.59.0"
        ),
        ArduinoBoard(
            name = "Teensy 3.2",
            fqbn = "teensy:avr:teensy32",
            category = "Teensy",
            description = "32-bit Cortex-M4 Teensy at 72 MHz (upgradable to 96 MHz), very reliable 5V tolerant board.",
            version = "1.58.0",
            latestVersion = "1.58.0"
        ),
        ArduinoBoard(
            name = "Teensy 3.5",
            fqbn = "teensy:avr:teensy35",
            category = "Teensy",
            description = "Cortex-M4 running at 120 MHz with dynamic Floating Point Unit (FPU) and SD card slot.",
            version = "1.58.0",
            latestVersion = "1.58.0"
        ),
        ArduinoBoard(
            name = "Teensy 3.6",
            fqbn = "teensy:avr:teensy36",
            category = "Teensy",
            description = "Cortex-M4 running at 180 MHz, equipped with dual USB controllers and high speed ADC.",
            version = "1.58.0",
            latestVersion = "1.58.0"
        ),
        ArduinoBoard(
            name = "Teensy LC",
            fqbn = "teensy:avr:teensylc",
            category = "Teensy",
            description = "Low-cost 32-bit ARM Cortex-M0+ running at 48 MHz, perfect for simple logic automation.",
            version = "1.58.0",
            latestVersion = "1.58.0"
        ),
        ArduinoBoard(
            name = "Teensy 2.0",
            fqbn = "teensy:avr:teensy20",
            category = "Teensy",
            description = "8-bit USB development board relying on ATmega32U4, built by PJRC.",
            version = "1.58.0",
            latestVersion = "1.58.0"
        ),
        ArduinoBoard(
            name = "Teensy++ 2.0",
            fqbn = "teensy:avr:teensypp20",
            category = "Teensy",
            description = "Large 8-bit board relying on AT90USB1286, providing massive PIN configurations.",
            version = "1.58.0",
            latestVersion = "1.58.0"
        ),

        // === BBC MICRO:BIT ===
        ArduinoBoard(
            name = "BBC micro:bit v1",
            fqbn = "sandeepmistry:nRF5:microbit",
            category = "BBC micro:bit",
            description = "nRF51822 based educational pocket-sized computer with 5x5 LED array and compass.",
            version = "2.2.0",
            latestVersion = "2.2.0"
        ),
        ArduinoBoard(
            name = "BBC micro:bit v2",
            fqbn = "sandeepmistry:nRF5:microbitv2",
            category = "BBC micro:bit",
            description = "nRF52833 based pocket computer with speaker, microphone, touch logo, and faster CPU.",
            version = "2.2.0",
            latestVersion = "2.3.1"
        ),
        ArduinoBoard(
            name = "Calliope mini",
            fqbn = "sandeepmistry:nRF5:calliope",
            category = "BBC micro:bit",
            description = "nRF51822 educational board with a beautiful star-shaped design and integrated motor driver.",
            version = "2.2.0",
            latestVersion = "2.2.0"
        ),
        ArduinoBoard(
            name = "Calliope mini 2",
            fqbn = "sandeepmistry:nRF5:calliope2",
            category = "BBC micro:bit",
            description = "Upgraded Calliope board utilizing nRF52833 for increased memory and computing capability.",
            version = "2.2.0",
            latestVersion = "2.2.0"
        ),

        // === SEEED STUDIO ===
        ArduinoBoard(
            name = "Seeed XIAO SAMD21",
            fqbn = "Seeeduino:samd:xiao",
            category = "Seeed Studio",
            description = "Ultra-small Cortex-M0+ board, widely used in miniature wearable devices.",
            version = "1.8.3",
            latestVersion = "1.8.5"
        ),
        ArduinoBoard(
            name = "Seeed XIAO nRF52840",
            fqbn = "Seeeduino:nrf52:xiao_nrf52840",
            category = "Seeed Studio",
            description = "Bluetooth 5.0 ARM Cortex-M4 tiny module featuring low power sleep state.",
            version = "1.1.0",
            latestVersion = "1.1.5"
        ),
        ArduinoBoard(
            name = "Seeed XIAO nRF52840 Sense",
            fqbn = "Seeeduino:nrf52:xiao_nrf52840_sense",
            category = "Seeed Studio",
            description = "XIAO nRF52840 board with built-in 6-axis IMU and high fidelity PDM microphone.",
            version = "1.1.0",
            latestVersion = "1.1.5"
        ),
        ArduinoBoard(
            name = "Seeed XIAO ESP32C3",
            fqbn = "Seeeduino:esp32:xiao_esp32c3",
            category = "Seeed Studio",
            description = "RISC-V single-core ESP32-C3 in ultra-compact thumb-sized footprint with battery charger.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "Seeed XIAO ESP32S3",
            fqbn = "Seeeduino:esp32:xiao_esp32s3",
            category = "Seeed Studio",
            description = "Powerful ESP32-S3 dual-core thumb-sized board, supporting Wi-Fi & BLE.",
            version = "2.0.11",
            latestVersion = "2.0.11"
        ),
        ArduinoBoard(
            name = "Seeeduino v4.2",
            fqbn = "Seeeduino:avr:seeeduinov4",
            category = "Seeed Studio",
            description = "ATmega328P based board with Grove connectors and dual 3.3V/5V operating voltage switch.",
            version = "1.8.3",
            latestVersion = "1.8.3"
        ),
        ArduinoBoard(
            name = "Seeeduino Mega",
            fqbn = "Seeeduino:avr:seeeduinomega",
            category = "Seeed Studio",
            description = "Compatible clone of Arduino Mega 2560 featuring Grove port additions.",
            version = "1.8.3",
            latestVersion = "1.8.3"
        ),
        ArduinoBoard(
            name = "Seeeduino Lotus",
            fqbn = "Seeeduino:avr:seeeduinolotus",
            category = "Seeed Studio",
            description = "Arduino Uno compatible board with 12 Grove connectors integrated on-board.",
            version = "1.8.3",
            latestVersion = "1.8.3"
        ),
        ArduinoBoard(
            name = "Seeeduino Nano",
            fqbn = "Seeeduino:avr:seeeduinonano",
            category = "Seeed Studio",
            description = "Small, robust form-factor board utilizing Type-C USB and Grove connectors.",
            version = "1.8.3",
            latestVersion = "1.8.3"
        ),
        ArduinoBoard(
            name = "Seeed Wio Terminal",
            fqbn = "Seeeduino:samd:wio_terminal",
            category = "Seeed Studio",
            description = "All-in-one SAMD21 system with 2.4\" LCD screen, WiFi/BLE, IMU, buzzer, and microphone.",
            version = "1.8.3",
            latestVersion = "1.8.8"
        ),

        // === OTHER BOARDS ===
        ArduinoBoard(
            name = "Adafruit ItsyBitsy M4",
            fqbn = "adafruit:samd:itsybitsym4",
            category = "Other Boards",
            description = "SAMD51 Cortex-M4 running at 120 MHz with hardware FPU in a tiny compact form factor.",
            version = "1.7.13",
            latestVersion = "1.7.13"
        ),
        ArduinoBoard(
            name = "Adafruit Feather M0",
            fqbn = "adafruit:samd:featherm0",
            category = "Other Boards",
            description = "Feather layout SAMD21 board, highly lightweight with battery connection support.",
            version = "1.7.13",
            latestVersion = "1.7.13"
        ),
        ArduinoBoard(
            name = "Adafruit Grand Central M4",
            fqbn = "adafruit:samd:grandcentralm4",
            category = "Other Boards",
            description = "Massive SAMD51 board matching Mega form factor, running at 120 MHz with 1MB flash.",
            version = "1.7.13",
            latestVersion = "1.7.13"
        ),
        ArduinoBoard(
            name = "SparkFun RedBoard",
            fqbn = "SparkFun:avr:redboard",
            category = "Other Boards",
            description = "SparkFun's optimized ATmega328P board with durable barrel jack and miniUSB.",
            version = "1.8.6",
            latestVersion = "1.8.6"
        ),
        ArduinoBoard(
            name = "SparkFun Artemis",
            fqbn = "SparkFun:apollo3:artemis",
            category = "Other Boards",
            description = "Ultra-low power Cortex-M4 running at 48MHz with BLE, designed for edge computing.",
            version = "2.2.1",
            latestVersion = "2.2.1"
        ),
        ArduinoBoard(
            name = "Digispark (8MHz)",
            fqbn = "digistump:avr:digispark",
            category = "Other Boards",
            description = "Attiny85 board, extremely cheap with built-in direct USB connector.",
            version = "1.6.7",
            latestVersion = "1.6.7"
        )
    )
}
