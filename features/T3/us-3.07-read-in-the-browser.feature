@T3 @US-3.07
Feature: US-3.07 Read in the browser
  As the admin
  I want to read my books on the PC with the same reader as the app
  So that I can continue where I was on the phone

  Background:
    Given the server is running
    And a browser is connected as the admin

  @web @approved
  Scenario: Continue on the PC where I stopped on the phone
    Given I read "Dracula" on the phone up to the sentence "The castle is a veritable prison"
    When I open "Dracula" in the browser
    Then the sentence "The castle is a veritable prison" is on the page shown

  @web @approved
  Scenario: Highlights made on the phone are visible on the PC
    Given I highlighted "I am the last of my race" with colour 1 on the phone
    When I open "Dracula" in the browser
    Then the text "I am the last of my race" is highlighted with colour 1

  @web @approved
  Scenario: The PC layout shows the annotations panel at the side
    Given the browser window is at least 1200 pixels wide
    When I open "Dracula" in the browser
    Then the annotations panel is shown next to the text

  @server @approved
  Scenario: Books are served in parts
    When the browser asks for bytes 0 to 1023 of the file of "Thinking in Systems"
    Then it receives exactly those 1024 bytes with the status "partial content"

  @web @approved
  Scenario: Download the file
    When I click "Download" on "Dracula"
    Then the browser saves the file "Dracula.epub"

  @server @approved
  Scenario: The reader settings of the PC are its own
    Given the phone uses the theme "Sepia"
    When I choose the theme "Dark" in the browser
    Then the phone still uses the theme "Sepia"
