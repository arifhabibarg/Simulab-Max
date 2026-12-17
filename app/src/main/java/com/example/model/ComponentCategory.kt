package com.example.model

enum class ComponentCategory(val title: String, val sidebarLabel: String) {
  SWITCHES_PUSH_BUTTONS("Switches & Push Buttons", "Switches &\nPush Buttons"),
  ELECTRICAL_DEVICES("Electrical Devices", "Electrical\nDevices"),
  PROTECTION_DEVICES("Protection Devices", "Protection\nDevices"),
  CONTROL_DEVICES("Control Devices", "Control\nDevices"),
  SENSOR_DEVICES("Sensor Devices", "Sensor\nDevices"),
  POWER_METERING("Power & Metering", "Power &\nMetering"),
  OTHER("Other", "Other"),
  CUSTOM_AI("My Photo Parts (AI)", "AI Photo\nParts"),
}
