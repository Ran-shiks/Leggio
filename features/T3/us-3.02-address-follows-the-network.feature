@T3 @US-3.02
Feature: US-3.02 The address follows the network
  As the admin
  I want the address and QR code to update by themselves
  So that the PC can connect whether I am at home or using the phone's hotspot

  @ui @approved
  Scenario: From home Wi-Fi to hotspot
    Given the server is running on the home Wi-Fi with the address "http://192.168.1.23:8080"
    When I turn off Wi-Fi and turn on the phone's hotspot
    Then the address changes to the hotspot address of the phone
    And the QR code changes with it
    And the access code does not change

  @ui @approved
  Scenario: Several networks at the same time
    Given the phone is on Wi-Fi and is also sharing a hotspot
    When I look at the server screen
    Then I see one address for each network, each labelled "Wi-Fi" or "Hotspot"

  @ui @approved
  Scenario: No local network
    Given the phone has neither Wi-Fi nor hotspot active
    When I tap "Start server"
    Then I see the message "Connect to a Wi-Fi network or turn on the hotspot to share your books"
