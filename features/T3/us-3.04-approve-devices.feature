@T3 @US-3.04
Feature: US-3.04 Approve new devices on the phone
  As the admin
  I want to decide on the phone who can enter
  So that a code seen by the wrong person is not enough

  Approving and promoting to admin are possible only on the phone.
  The "Guest" choice becomes available in T4.

  Background:
    Given the server is running
    And a new browser "Laptop – Chrome on Windows" at 192.168.1.40 is waiting for approval

  @ui @approved
  Scenario: The request appears on the phone
    Then the phone shows a notification "New device wants to enter"
    And the request shows "Laptop – Chrome on Windows" and "192.168.1.40"
    And the request offers "Admin" and "Reject"

  @server @approved
  Scenario: Approve as admin
    When I approve the request as admin on the phone
    Then the browser enters as the admin
    And the device "Laptop – Chrome on Windows" belongs to the profile "owner"

  @server @approved
  Scenario: Reject
    When I reject the request on the phone
    Then the browser sees "Your request was rejected"
    And the browser has no session

  @server @approved
  Scenario: A request without an answer expires after 2 minutes
    When 2 minutes pass without an answer
    Then the browser sees "No answer from the phone. Try again."
    And the request disappears from the phone

  @server @approved
  Scenario: There is no way to approve from a browser
    Given a browser is connected as the admin
    When it tries to approve the waiting request through the API
    Then the answer is "not found"
