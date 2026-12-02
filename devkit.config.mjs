// devkit-init writes only the nginx file installer here: this repo has its own deploy
// (scripts/deploy/deploy-hub.sh) and no dev runner, so every other output stays off.
export default {
  generated: {
    runner: false,
    scripts: false,
    deploy: false,
    guard: false,
    siteInstall: true,
  },
}
