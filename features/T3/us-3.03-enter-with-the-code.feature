@T3 @US-3.03
Feature: US-3.03 Enter with the access code
  As the admin
  I want every browser to type the current code before entering
  So that only someone near my phone, right now, can get in

  Background:
    Given the server is running with the access code "481902"

  @server @approved
  Scenario: A new browser with the right code waits for approval
    When a new browser sends the code "481902" and the name "Laptop"
    Then the answer is "waiting for approval"
    And the browser receives a device id and a device secret
    And the phone shows an approval request for "Laptop"

  @server @approved
  Scenario: A wrong code is refused
    When a browser sends the code "000000"
    Then the answer is "wrong code"
    And no approval request is shown on the phone

  @server @approved
  Scenario: Five wrong codes block the address for 5 minutes
    Given a browser at 192.168.1.40 has sent 5 wrong codes
    When it sends the code "481902"
    Then the answer is "too many attempts"
    And after 5 minutes the code "481902" is accepted from 192.168.1.40

  @server @approved
  Scenario: An approved browser enters with the code only
    Given the browser "Laptop" was approved as admin when the server ran before
    When it sends the code "481902" with its device id and device secret
    Then it enters as the admin without a new approval request

  @server @approved
  Scenario: An approved browser still needs the current code
    Given the browser "Laptop" was approved as admin when the server ran before
    When it sends an old code with its device id and device secret
    Then the answer is "wrong code"

  @server @approved
  Scenario: A wrong device secret is treated as a new browser
    When a browser sends the code "481902" with a known device id and a wrong device secret
    Then the answer is "waiting for approval"

  @web @approved
  Scenario: The entry page of a new browser
    When I open the server address in a browser that was never approved
    Then I see a field for the 6-digit code
    And I see a field for my name

  @web @approved
  Scenario: The entry page of an approved browser
    When I open the server address in a browser that was approved before
    Then I see a field for the 6-digit code
    And I see no field for my name
