@T4 @US-4.07
Feature: US-4.07 Manage guests and roles
  As the admin
  I want to see my guests, change their role and remove them
  So that access always matches who I trust today

  @ui @approved
  Scenario: The guest list
    Given "Marco" and "Giulia" are guests
    When I open "Guests" on the phone
    Then I see each guest with devices, shared shelves, permissions and last access

  @web @approved
  Scenario: Manage guests from the browser
    Given "Marco" is a guest
    When I open "Guests" in the browser as the admin
    Then I can change Marco's shared shelves and permissions

  @server @approved
  Scenario: Move an admin device to guest
    Given the device "Office PC" belongs to the admin
    When I move "Office PC" to guest with the name "Office"
    Then a guest profile "Office" exists with "Office PC" as its device
    And "Office PC" is signed out and enters as "Office" next time

  @ui @approved
  Scenario: Promoting a guest to admin is possible only on the phone
    Given the device "Marco's laptop" belongs to the guest "Marco"
    When I choose "Make admin" on the phone and confirm
    Then "Marco's laptop" belongs to the admin profile
    And the browser offers no "Make admin" option

  @server @approved
  Scenario: Revoke a guest's device
    Given "Marco" is connected from "Marco's laptop"
    When I revoke "Marco's laptop"
    Then "Marco's laptop" receives "session.revoked"
    And the profile "Marco" and his annotations are kept

  @domain @approved
  Scenario: Delete a guest with everything they wrote
    Given "Marco" has 8 highlights and 2 notes and 1 device
    When I delete the guest "Marco" and confirm "8 highlights and 2 notes will be deleted"
    Then the profile "Marco", his device, positions and annotations no longer exist
