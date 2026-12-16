@T3 @US-3.08
Feature: US-3.08 Changes appear on every device at once
  As the admin
  I want highlights and notes to show up immediately on my other devices
  So that the phone and the PC always show the same book

  Background:
    Given the server is running
    And "Dracula" is open on the phone and in a browser connected as the admin

  @web @approved
  Scenario: A highlight made on the PC appears on the phone
    When I highlight "The castle is a veritable prison" with colour 2 in the browser
    Then the phone shows that highlight within 2 seconds

  @web @approved
  Scenario: A note edited on the phone appears on the PC
    Given the highlight "The castle is a veritable prison" has the note "Compare with chapter 1"
    When I change the note on the phone to "Compare with chapter 4"
    Then the browser shows the note "Compare with chapter 4" within 2 seconds

  @web @approved
  Scenario: A deleted highlight disappears everywhere
    Given the text "The castle is a veritable prison" is highlighted with colour 2
    When I delete the highlight in the browser
    Then the phone no longer shows it within 2 seconds

  @web @approved
  Scenario: Moving ahead on one device is offered on the other, without jumping
    Given the browser shows "Dracula" at 30%
    When I read on the phone up to 42%, in chapter 7
    Then the browser stays at 30%
    And the browser shows "You reached 42% · Chapter 7 on the phone – go there?"
    When I choose "Go there"
    Then the browser shows "Dracula" at 42%

  @web @approved
  Scenario: The offer can be dismissed
    Given the browser shows the offer to go to 42%
    When I choose "Stay here"
    Then the offer disappears and the browser stays where it is

  @server @approved
  Scenario: Every browser of the admin receives the change
    Given another browser is connected as the admin without "Dracula" open
    When I highlight text in "Dracula" on the phone
    Then both of the admin's browsers receive "annotation.changed"
