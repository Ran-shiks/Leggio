@T5 @US-5.07 @manual
Feature: US-5.07 Final checklist before calling the v1 done
  As the admin
  I want to try the whole app in real conditions
  So that the v1 is ready for daily use

  @approved
  Scenario: One hour with the screen off
    Given the server is running and I read on the PC for an hour with the phone screen off
    Then the server never stops and every highlight reaches the phone

  @approved
  Scenario: A phone brand with aggressive battery saving
    Given a Xiaomi, Samsung or Huawei phone with Leggio excluded from battery optimisation
    When the server runs for 30 minutes with the screen off
    Then the PC can still read and annotate

  @approved
  Scenario: Walk away and come back
    Given I am highlighting on the PC
    When I take the phone out of Wi-Fi range for 5 minutes and come back
    Then the highlights made meanwhile reach the phone

  @approved
  Scenario: Change phone
    When I make a backup, install Leggio on another phone and restore it
    Then I find all my books, shelves, notes and guests

  @approved
  Scenario: Italian and English
    When I switch the phone between Italian and English
    Then no screen shows untranslated text
