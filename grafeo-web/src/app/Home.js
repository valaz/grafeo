import React, {Component} from 'react';
import IndicatorList from "../indicator/IndicatorList";
import {withRouter} from "react-router-dom";
import {Button, Grid, withStyles} from '@material-ui/core';
import {demoLogin} from "../util/APIUtils";
import {ACCESS_TOKEN, RECAPTCHA_SITE_KEY} from "../constants";
import ReactGA from 'react-ga';
import {FormattedMessage, injectIntl} from "react-intl";
import LinearDeterminate from "../common/LinearDeterminate";
import Notification from "../common/Notification";
import ReCAPTCHA from "react-google-recaptcha";

const styles = theme => ({
    button: {
        margin: 0,
    },
    root: {
        padding: '16px',
        background: '#f1f1f1'
    }
});
const gridSize = {
    xs: 12,
    sm: 8,
    md: 6,
    lg: 3,
};

class Home extends Component {

    constructor(props) {
        super(props);
        this.state = {
            isLoading: false,
            recaptchaToken: null,
            notification: {
                open: false,
                message: ''
            }
        };
        this.handleDemo = this.handleDemo.bind(this);
        this.onCaptchaChange = this.onCaptchaChange.bind(this);
        this.clearNotification = this.clearNotification.bind(this);
    }

    componentWillMount() {
        document.title = "Grafeo";
    }

    onCaptchaChange(token) {
        this.setState({
            recaptchaToken: token || null
        });
    }

    clearNotification() {
        this.setState({
            notification: {
                open: false,
                message: ''
            }
        });
    }

    notification() {
        let {notification} = this.state;
        return (
            <Notification open={notification.open} message={notification.message}
                          cleanup={this.clearNotification}/>
        )
    }

    handleDemo() {
        if (!this.state.recaptchaToken) {
            return;
        }
        ReactGA.event({
            category: 'User',
            action: 'Generated Demo User'
        });
        this.setState({
            isLoading: true
        });
        demoLogin({recaptchaToken: this.state.recaptchaToken})
            .then(response => {
                this.setState({
                    isLoading: false
                });
                console.log("Clearing Local Storage - new Demo")
                localStorage.clear();
                localStorage.setItem(ACCESS_TOKEN, response.accessToken);
                this.props.onLogin();
            }).catch(error => {
            if (this.recaptcha && this.recaptcha.reset) {
                this.recaptcha.reset();
            }
            if (error && error.status === 401) {
                this.setState({
                    isLoading: false,
                    recaptchaToken: null,
                    notification: {
                        open: true,
                        message: this.props.intl.formatMessage({id: 'login.notification.incorrect'})
                    }
                });
            } else {
                this.setState({
                    isLoading: false,
                    recaptchaToken: null,
                    notification: {
                        open: true,
                        message: (error && error.message) || this.props.intl.formatMessage({id: 'notification.error'})
                    }
                });
            }
        });
    }

    render() {
        const {classes} = this.props;
        if (this.state.isLoading) {
            return (
                <div className={classes.root}>
                    {this.notification()}
                    <LinearDeterminate timeout={5000}/>
                </div>)
        }
        if (this.props.isAuthenticated) {
            return <IndicatorList {...this.props}/>
        } else {
            return (
                <div style={{padding: 24, background: '#f1f1f1'}}>
                    {this.notification()}
                    <Grid item xs={12}>
                        <Grid container
                              justify="center"
                              direction='column'
                              spacing={16}>
                            <Grid container item spacing={0} justify="center" margin='dense'>
                                <Grid item {...gridSize}>
                                    <ReCAPTCHA
                                        ref={el => this.recaptcha = el}
                                        sitekey={RECAPTCHA_SITE_KEY}
                                        onChange={this.onCaptchaChange}
                                    />
                                </Grid>
                            </Grid>
                            <Grid container item spacing={0} justify="center" margin='dense'>
                                <Grid item {...gridSize}>
                                    <Button fullWidth variant="contained" size="large" color="secondary"
                                            disabled={!this.state.recaptchaToken}
                                            className={classes.button}
                                            onClick={this.handleDemo}>
                                        <FormattedMessage id="common.demo"/>
                                    </Button>
                                </Grid>
                            </Grid>
                        </Grid>
                    </Grid>
                </div>
            )
        }
    }
}

export default injectIntl(withRouter(withStyles(styles)(Home)));
