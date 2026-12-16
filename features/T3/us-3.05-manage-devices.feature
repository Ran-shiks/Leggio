@T3 @US-3.05
Feature: US-3.05 See and revoke devices
  As the admin
  I want to see which devices can enter and remove the ones I no longer trust
  So that I stay in control of who reads my books

  Background:
    Given the server is running
    And the devices "Laptop" and "Office PC" are approved as admin

  @ui @approved
  Scenario: The device list on the phone
    When I open "Devices" on the phone
    Then I see "Laptop" and "Office PC" with role, last access and whether they are connected now

  @web @approved
  Scenario: The device list in the browser
    Given "Laptop" is connected as the admin
    When I open "Devices" in the browser
    Then I see "Laptop" and "Office PC"

  @server @approved
  Scenario: Revoke a connected device
    Given "Office PC" is connected
    When I revoke "Office PC"
    Then "Office PC" receives the event "session.revoked"
    And its next request is refused

  @server @approved
  Scenario: A revoked device must be approved again
    Given "Office PC" was revoked
    When "Office PC" sends the current code with its device id and device secret
    Then the answer is "waiting for approval"
