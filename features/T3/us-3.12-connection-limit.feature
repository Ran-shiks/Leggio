@T3 @US-3.12
Feature: US-3.12 Limit the number of connected devices
  As the admin
  I want a maximum number of devices connected at the same time
  So that the phone stays responsive

  @server @approved
  Scenario: The sixth device has to wait
    Given the server is running with the device limit 5
    And 5 devices are connected
    When a sixth approved device sends the current code
    Then the answer is "Too many devices connected (5). Try again later."

  @server @approved
  Scenario: A place frees up when a device leaves
    Given the server is running with the device limit 5
    And 5 devices are connected
    When one of them logs out
    Then a sixth approved device can enter
