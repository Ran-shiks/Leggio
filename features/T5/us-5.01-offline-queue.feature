@T5 @US-5.01
Feature: US-5.01 Keep reading when the phone is out of reach
  As a reader in the browser
  I want to keep reading and annotating if the phone disconnects
  So that nothing I do is lost

  Background:
    Given "Dracula" is open in a browser connected as the admin

  @web @approved
  Scenario: The open book stays readable
    When the server becomes unreachable
    Then I see the banner "Phone not reachable – changes will be saved when it comes back"
    And I can still turn the pages of "Dracula"

  @web @approved
  Scenario: Changes made offline are queued
    Given the server is unreachable
    When I highlight "The castle is a veritable prison" with colour 2 and move to 45%
    Then the browser keeps 2 changes waiting
    And the highlight is shown on the page

  @web @approved
  Scenario: Queued changes are sent when the phone comes back
    Given the browser keeps 2 changes waiting
    When the server is reachable again
    Then the changes are sent in one sync request
    And the phone shows the highlight and the position 45%
    And the banner disappears

  @web @approved
  Scenario: The queue survives closing the browser tab
    Given the browser keeps 2 changes waiting
    When I close the tab, the server comes back and I open Leggio again in the same browser
    Then the 2 changes are sent

  @server @approved
  Scenario: Each queued change is applied once
    Given the browser sends a sync request with the change "op-17"
    When it sends the same change "op-17" again
    Then the change is applied only once
