@T4 @US-4.01
Feature: US-4.01 Let someone in as a guest
  As the admin
  I want to approve a friend as a guest
  So that they can read some of my books without getting my powers

  Background:
    Given the server is running
    And a new browser sent the current code with the name "Marco"

  @ui @approved
  Scenario: The approval request offers "Guest"
    Then the request on the phone offers "Guest", "Admin" and "Reject"

  @server @approved
  Scenario: Approving as guest creates a guest profile
    When I approve the request as guest
    Then there is a profile "Marco" with role "guest"
    And the browser enters as "Marco"
    And "Marco" cannot download and cannot upload

  @server @approved
  Scenario: A guest comes back with the code only
    Given "Marco" was approved as guest and read "Emma" up to 20%
    When the server is started again and "Marco" sends the new code with his device id and device secret
    Then he enters as "Marco" without a new approval request
    And "Emma" opens at 20% for him

  @server @approved
  Scenario: Two guests with the same name are kept apart
    Given a guest profile "Marco" already exists
    When I approve a different new browser named "Marco" as guest
    Then there are two guest profiles, shown as "Marco" and "Marco (2)"
